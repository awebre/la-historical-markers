using './main.bicep'

param location = 'southcentralus'
param managedEnvironmentName = 'lahm-prod-env'
param customDomainCertName = 'cloudflare-lahm'
param customDomainName = 'api.lahistoricalmarkers.com'
param photosStorageAccountName = 'lahmphotos'
param photosContainerName = 'marker-photos'
param queuesStorageAccountName = 'lahistoricalmarkersprod'
param apiAppName = 'lahm-prod'
param workersAppName = 'lahm-workers-prod'
param fromEmail = 'noreply@lahistoricalmarkers.com'
param notificationToEmails = 'austin@thewebres.com'
param securityAlertEmails = 'dev@thewebres.com'
param photosBaseUrl = 'https://photos.lahistoricalmarkers.com/marker-photos'
param deepLinkBaseUrl = 'lahm:///admin/marker/'
param enableCloudflareIpRestrictions = true

param migratorImageTag = readEnvironmentVariable('MIGRATOR_IMAGE_TAG')
param migrationOnly = readEnvironmentVariable('MIGRATION_ONLY', 'false') == 'true'
param apiImageTag = readEnvironmentVariable('API_IMAGE_TAG')
param workersImageTag = readEnvironmentVariable('WORKERS_IMAGE_TAG')
param bootstrapAdminEmail = readEnvironmentVariable('BOOTSTRAP_ADMIN_EMAIL', '')
param androidSha256Fingerprints = readEnvironmentVariable('ANDROID_SHA256_FINGERPRINTS', '')

param sqlConnectionString = readEnvironmentVariable('SQL_CONNECTION_STRING')
param resendApiKey = readEnvironmentVariable('RESEND_API_KEY')
param jwtSigningKey = readEnvironmentVariable('JWT_SIGNING_KEY')
param fcmServiceAccountJson = readEnvironmentVariable('FCM_SERVICE_ACCOUNT_JSON', '')
