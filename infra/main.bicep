targetScope = 'resourceGroup'

@description('Azure region for Container Apps resources.')
param location string = resourceGroup().location

@description('Existing Container Apps managed environment name.')
param managedEnvironmentName string = 'lahm-prod-env'

@description('Existing TLS certificate name in the Container Apps environment for the custom API domain.')
param customDomainCertName string = 'cloudflare-lahm'

@description('Public API custom hostname (also used as WebAuthn RP ID).')
param customDomainName string = 'api.lahistoricalmarkers.com'

@description('Existing Blob storage account name for marker photos.')
param photosStorageAccountName string = 'lahmphotos'

@description('Blob container name for marker photos.')
param photosContainerName string = 'marker-photos'

@description('Existing Queue storage account name for background worker queues.')
param queuesStorageAccountName string = 'lahistoricalmarkersprod'

@description('Container App name for the public API.')
param apiAppName string = 'lahm-prod'

@description('Container App name for the background queue workers.')
param workersAppName string = 'lahm-workers-prod'

@description('Docker Hub image repository for the API.')
param apiImageRepository string = 'awebre/la-historical-markers'

@description('Docker image tag for the API.')
param apiImageTag string

@description('Docker Hub image repository for the Queue Workers.')
param workersImageRepository string = 'awebre/lahm-queue-workers'

@description('Docker image tag for the Queue Workers.')
param workersImageTag string

@description('Immutable image tag of the database migration job.')
param migratorImageTag string

@description('Deploy the migration job first, leaving both live Container Apps unchanged in incremental mode.')
param migrationOnly bool = false

@description('Sender email address for Resend notifications and invites.')
param fromEmail string = 'noreply@lahistoricalmarkers.com'

@description('Comma-separated email addresses that receive moderation notifications.')
param notificationToEmails string = 'austin@thewebres.com'

@description('Comma-separated email addresses that receive admin security alerts.')
param securityAlertEmails string = 'dev@thewebres.com'

@description('Public base URL for marker photos rendered in moderation notification emails.')
param photosBaseUrl string = 'https://photos.lahistoricalmarkers.com/marker-photos'

@description('Deep link base URL used in moderation notification emails.')
param deepLinkBaseUrl string = 'lahm:///admin/marker/'

@description('Optional bootstrap Admin email seeded on startup when no Admin exists yet.')
param bootstrapAdminEmail string = ''

@description('Comma-separated SHA-256 certificate fingerprints for Android release APK passkeys & App Links.')
param androidSha256Fingerprints string = ''

@description('Restrict API Container App ingress strictly to Cloudflare IPv4 proxy ranges.')
param enableCloudflareIpRestrictions bool = true

@secure()
@description('Azure SQL Database connection string.')
param sqlConnectionString string

@secure()
@description('Resend API key (scoped to sending on lahistoricalmarkers.com).')
param resendApiKey string

@secure()
@description('Shared >=32-byte HMAC signing key for JWTs and invite code hashes.')
param jwtSigningKey string

@secure()
@description('Optional Firebase service account JSON (raw or base64-encoded) for FCM HTTP v1 push notifications.')
param fcmServiceAccountJson string = ''

// Official Cloudflare IPv4 proxy ranges (https://www.cloudflare.com/ips-v4)
var cloudflareIpv4Ranges = [
  '173.245.48.0/20'
  '103.21.244.0/22'
  '103.22.200.0/22'
  '103.31.4.0/22'
  '141.101.64.0/18'
  '108.162.192.0/18'
  '190.93.240.0/20'
  '188.114.96.0/20'
  '197.234.240.0/22'
  '198.41.128.0/17'
  '162.158.0.0/15'
  '104.16.0.0/13'
  '104.24.0.0/14'
  '172.64.0.0/13'
  '131.0.72.0/22'
]

var cloudflareIpRestrictions = [
  for (cidr, idx) in cloudflareIpv4Ranges: {
    name: 'cloudflare-ipv4-${idx + 1}'
    description: 'Allow traffic proxied through Cloudflare'
    ipAddressRange: cidr
    action: 'Allow'
  }
]

var ipSecurityRestrictions = enableCloudflareIpRestrictions ? cloudflareIpRestrictions : []

var queueNames = [
  'la-hm-approvals-2'
  'la-hm-approvals-2-poison'
  'la-hm-user-reports-2'
  'la-hm-user-reports-2-poison'
  'la-hm-user-feedback-2'
  'la-hm-user-feedback-2-poison'
  'la-hm-invites'
  'la-hm-invites-poison'
  'la-hm-submission-updates'
  'la-hm-submission-updates-poison'
  'la-hm-security-alerts'
  'la-hm-security-alerts-poison'
]

resource managedEnvironment 'Microsoft.App/managedEnvironments@2025-01-01' existing = {
  name: managedEnvironmentName
}

resource customDomainCert 'Microsoft.App/managedEnvironments/certificates@2025-01-01' existing = {
  parent: managedEnvironment
  name: customDomainCertName
}

resource photosStorageAccount 'Microsoft.Storage/storageAccounts@2023-05-01' existing = {
  name: photosStorageAccountName
}

resource photosBlobService 'Microsoft.Storage/storageAccounts/blobServices@2023-05-01' existing = {
  parent: photosStorageAccount
  name: 'default'
}

resource markerPhotosContainer 'Microsoft.Storage/storageAccounts/blobServices/containers@2023-05-01' = {
  parent: photosBlobService
  name: photosContainerName
  properties: {
    publicAccess: 'Blob'
  }
}

resource queuesStorageAccount 'Microsoft.Storage/storageAccounts@2023-05-01' existing = {
  name: queuesStorageAccountName
}

resource queueService 'Microsoft.Storage/storageAccounts/queueServices@2023-05-01' existing = {
  parent: queuesStorageAccount
  name: 'default'
}

resource queues 'Microsoft.Storage/storageAccounts/queueServices/queues@2023-05-01' = [
  for queueName in queueNames: {
    parent: queueService
    name: queueName
  }
]

resource migrator 'Microsoft.App/jobs@2025-01-01' = {
  name: 'lahm-migrator-prod'
  location: location
  properties: {
    environmentId: managedEnvironment.id
    configuration: {
      triggerType: 'Manual'
      replicaTimeout: 600
      replicaRetryLimit: 0
      manualTriggerConfig: {
        parallelism: 1
        replicaCompletionCount: 1
      }
      secrets: [
        {
          name: 'sql'
          value: sqlConnectionString
        }
      ]
    }
    template: {
      containers: [
        {
          name: 'migrator'
          image: 'awebre/lahm-migrator:${migratorImageTag}'
          resources: {
            cpu: json('0.25')
            memory: '0.5Gi'
          }
          env: [
            {
              name: 'ConnectionStrings__DefaultConnection'
              secretRef: 'sql'
            }
          ]
        }
      ]
    }
  }
}

resource apiApp 'Microsoft.App/containerApps@2025-01-01' = if (!migrationOnly) {
  name: apiAppName
  location: location
  identity: {
    type: 'SystemAssigned'
  }
  properties: {
    managedEnvironmentId: managedEnvironment.id
    configuration: {
      activeRevisionsMode: 'Single'
      ingress: {
        external: true
        targetPort: 8080
        transport: 'Auto'
        allowInsecure: false
        customDomains: [
          {
            name: customDomainName
            bindingType: 'SniEnabled'
            certificateId: customDomainCert.id
          }
        ]
        ipSecurityRestrictions: ipSecurityRestrictions
      }
      secrets: [
        {
          name: 'awebre-sql'
          value: sqlConnectionString
        }
        {
          name: 'jwt-signing-key'
          value: jwtSigningKey
        }
      ]
    }
    template: {
      containers: [
        {
          name: apiAppName
          image: '${apiImageRepository}:${apiImageTag}'
          resources: {
            cpu: json('0.25')
            memory: '0.5Gi'
          }
          env: [
            {
              name: 'ConnectionStrings__DefaultConnection'
              secretRef: 'awebre-sql'
            }
            {
              name: 'FromEmail'
              value: fromEmail
            }
            {
              name: 'JwtSettings__SigningKey'
              secretRef: 'jwt-signing-key'
            }
            {
              name: 'StorageSettings__Account'
              value: photosStorageAccount.name
            }
            {
              name: 'StorageSettings__Uri'
              value: 'https://${photosStorageAccount.name}.blob.${environment().suffixes.storage}'
            }
            {
              name: 'StorageSettings__Container'
              value: markerPhotosContainer.name
            }
            {
              name: 'QueueSettings__Uri'
              value: 'https://${queuesStorageAccount.name}.queue.${environment().suffixes.storage}/'
            }
            {
              name: 'PasskeySettings__RpId'
              value: customDomainName
            }
            {
              name: 'PasskeySettings__AndroidSha256Fingerprints'
              value: androidSha256Fingerprints
            }
            {
              name: 'AuthSettings__BootstrapAdminEmail'
              value: trim(bootstrapAdminEmail)
            }
            {
              name: 'NotificationSettings__DeepLinkBaseUrl'
              value: deepLinkBaseUrl
            }
          ]
        }
      ]
      scale: {
        minReplicas: 0
        maxReplicas: 1
        rules: [
          {
            name: 'http-scaling'
            http: {
              metadata: {
                concurrentRequests: '10'
              }
            }
          }
          {
            name: 'daytime-warm'
            custom: {
              type: 'cron'
              metadata: {
                timezone: 'America/Chicago'
                start: '0 9 * * *'
                end: '0 16 * * *'
                desiredReplicas: '1'
              }
            }
          }
        ]
      }
    }
  }
  dependsOn: [
    queues
  ]
}

resource workersApp 'Microsoft.App/containerApps@2025-01-01' = if (!migrationOnly) {
  name: workersAppName
  location: location
  identity: {
    type: 'SystemAssigned'
  }
  properties: {
    managedEnvironmentId: managedEnvironment.id
    configuration: {
      activeRevisionsMode: 'Single'
      secrets: concat([
        {
          name: 'awebre-sql'
          value: sqlConnectionString
        }
        {
          name: 'resend-api-key'
          value: resendApiKey
        }
        {
          name: 'jwt-signing-key'
          value: jwtSigningKey
        }
      ], empty(fcmServiceAccountJson) ? [] : [
        {
          name: 'fcm-service-account-json'
          value: fcmServiceAccountJson
        }
      ])
    }
    template: {
      containers: [
        {
          name: workersAppName
          image: '${workersImageRepository}:${workersImageTag}'
          resources: {
            cpu: json('0.25')
            memory: '0.5Gi'
          }
          env: concat([
            {
              name: 'ConnectionStrings__DefaultConnection'
              secretRef: 'awebre-sql'
            }
            {
              name: 'Resend__ApiKey'
              secretRef: 'resend-api-key'
            }
            {
              name: 'FromEmail'
              value: fromEmail
            }
            {
              name: 'JwtSettings__SigningKey'
              secretRef: 'jwt-signing-key'
            }
            {
              name: 'QueueSettings__Uri'
              value: 'https://${queuesStorageAccount.name}.queue.${environment().suffixes.storage}/'
            }
            {
              name: 'PasskeySettings__RpId'
              value: customDomainName
            }
            {
              name: 'NotificationSettings__ToEmails'
              value: notificationToEmails
            }
            {
              name: 'NotificationSettings__SecurityAlertEmails'
              value: securityAlertEmails
            }
            {
              name: 'NotificationSettings__PhotosBaseUrl'
              value: photosBaseUrl
            }
            {
              name: 'NotificationSettings__DeepLinkBaseUrl'
              value: deepLinkBaseUrl
            }
          ], empty(fcmServiceAccountJson) ? [] : [
            {
              name: 'Fcm__ServiceAccountJson'
              secretRef: 'fcm-service-account-json'
            }
          ])
        }
      ]
      scale: {
        minReplicas: 0
        maxReplicas: 1
        pollingInterval: 10
        rules: [
          {
            name: 'approval'
            azureQueue: {
              accountName: queuesStorageAccount.name
              identity: 'system'
              queueName: 'la-hm-approvals-2'
              queueLength: 10
            }
          }
          {
            name: 'user-reports'
            azureQueue: {
              accountName: queuesStorageAccount.name
              identity: 'system'
              queueName: 'la-hm-user-reports-2'
              queueLength: 10
            }
          }
          {
            name: 'user-feedback'
            azureQueue: {
              accountName: queuesStorageAccount.name
              identity: 'system'
              queueName: 'la-hm-user-feedback-2'
              queueLength: 5
            }
          }
          {
            name: 'invites'
            azureQueue: {
              accountName: queuesStorageAccount.name
              identity: 'system'
              queueName: 'la-hm-invites'
              queueLength: 1
            }
          }
          {
            name: 'submission-updates'
            azureQueue: {
              accountName: queuesStorageAccount.name
              identity: 'system'
              queueName: 'la-hm-submission-updates'
              queueLength: 1
            }
          }
          {
            name: 'security-alerts'
            azureQueue: {
              accountName: queuesStorageAccount.name
              identity: 'system'
              queueName: 'la-hm-security-alerts'
              queueLength: 1
            }
          }
        ]
      }
    }
  }
  dependsOn: [
    queues
  ]
}

output apiFqdn string = migrationOnly ? '' : apiApp!.properties.configuration.ingress.fqdn
output apiPrincipalId string = migrationOnly ? '' : apiApp!.identity.principalId
output workersPrincipalId string = migrationOnly ? '' : workersApp!.identity.principalId
