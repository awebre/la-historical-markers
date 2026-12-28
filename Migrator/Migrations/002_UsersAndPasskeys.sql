IF OBJECT_ID('dbo.Users', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[Users](
        [Id] UNIQUEIDENTIFIER NOT NULL PRIMARY KEY,
        [UserName] NVARCHAR(128) NOT NULL UNIQUE,
        [DisplayName] NVARCHAR(128) NOT NULL,
        [SecurityStamp] NVARCHAR(64) NOT NULL,
        [IsActive] BIT NOT NULL CONSTRAINT [DF_Users_IsActive] DEFAULT (1),
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_Users_CreatedAt] DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF OBJECT_ID('dbo.UserRoles', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[UserRoles](
        [UserId] UNIQUEIDENTIFIER NOT NULL CONSTRAINT [FK_UserRoles_Users] FOREIGN KEY REFERENCES [dbo].[Users]([Id]) ON DELETE CASCADE,
        [Role] NVARCHAR(64) NOT NULL,
        CONSTRAINT [PK_UserRoles] PRIMARY KEY ([UserId], [Role])
    );
END
GO

IF OBJECT_ID('dbo.UserPasskeys', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[UserPasskeys](
        [CredentialId] VARBINARY(1024) NOT NULL CONSTRAINT [PK_UserPasskeys] PRIMARY KEY NONCLUSTERED,
        [UserId] UNIQUEIDENTIFIER NOT NULL CONSTRAINT [FK_UserPasskeys_Users] FOREIGN KEY REFERENCES [dbo].[Users]([Id]) ON DELETE CASCADE,
        [PublicKey] VARBINARY(MAX) NOT NULL,
        [SignCount] BIGINT NOT NULL CONSTRAINT [DF_UserPasskeys_SignCount] DEFAULT (0),
        [Transports] NVARCHAR(256) NULL,
        [IsUserVerified] BIT NOT NULL CONSTRAINT [DF_UserPasskeys_IsUserVerified] DEFAULT (0),
        [IsBackupEligible] BIT NOT NULL CONSTRAINT [DF_UserPasskeys_IsBackupEligible] DEFAULT (0),
        [IsBackedUp] BIT NOT NULL CONSTRAINT [DF_UserPasskeys_IsBackedUp] DEFAULT (0),
        [AttestationObject] VARBINARY(MAX) NOT NULL,
        [ClientDataJson] VARBINARY(MAX) NOT NULL,
        [Name] NVARCHAR(128) NULL,
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_UserPasskeys_CreatedAt] DEFAULT (SYSUTCDATETIME()),
        [LastUsedAt] DATETIMEOFFSET NULL
    );
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_UserPasskeys_UserId'
      AND object_id = OBJECT_ID('dbo.UserPasskeys')
)
BEGIN
    CREATE INDEX [IX_UserPasskeys_UserId] ON [dbo].[UserPasskeys]([UserId]);
END
GO

IF OBJECT_ID('dbo.AuthChallenges', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[AuthChallenges](
        [Id] UNIQUEIDENTIFIER NOT NULL PRIMARY KEY,
        [Purpose] VARCHAR(32) NOT NULL,
        [UserId] UNIQUEIDENTIFIER NULL,
        [InviteId] UNIQUEIDENTIFIER NULL,
        [UserName] NVARCHAR(128) NULL,
        [DisplayName] NVARCHAR(128) NULL,
        [StateJson] NVARCHAR(MAX) NOT NULL,
        [ExpiresAt] DATETIMEOFFSET NOT NULL,
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_AuthChallenges_CreatedAt] DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF OBJECT_ID('dbo.UserSessions', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[UserSessions](
        [Id] UNIQUEIDENTIFIER NOT NULL PRIMARY KEY,
        [UserId] UNIQUEIDENTIFIER NOT NULL CONSTRAINT [FK_UserSessions_Users] FOREIGN KEY REFERENCES [dbo].[Users]([Id]) ON DELETE CASCADE,
        [RefreshTokenHash] CHAR(64) NOT NULL UNIQUE,
        [DeviceLabel] NVARCHAR(128) NULL,
        [ExpiresAt] DATETIMEOFFSET NOT NULL,
        [RevokedAt] DATETIMEOFFSET NULL,
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_UserSessions_CreatedAt] DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_UserSessions_UserId'
      AND object_id = OBJECT_ID('dbo.UserSessions')
)
BEGIN
    CREATE INDEX [IX_UserSessions_UserId] ON [dbo].[UserSessions]([UserId]);
END
GO

IF OBJECT_ID('dbo.Invites', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[Invites](
        [Id] UNIQUEIDENTIFIER NOT NULL PRIMARY KEY,
        [Email] NVARCHAR(256) NOT NULL,
        [TargetRole] NVARCHAR(64) NOT NULL,
        [TargetUserId] UNIQUEIDENTIFIER NULL CONSTRAINT [FK_Invites_Users] FOREIGN KEY REFERENCES [dbo].[Users]([Id]) ON DELETE CASCADE,
        [CreatedByUserId] UNIQUEIDENTIFIER NULL,
        [CodeHash] CHAR(64) NULL,
        [ResendCount] INT NOT NULL CONSTRAINT [DF_Invites_ResendCount] DEFAULT (0),
        [SentAt] DATETIMEOFFSET NULL,
        [ExpiresAt] DATETIMEOFFSET NULL,
        [UsedAt] DATETIMEOFFSET NULL,
        [RevokedAt] DATETIMEOFFSET NULL,
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_Invites_CreatedAt] DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_Invites_CodeHash'
      AND object_id = OBJECT_ID('dbo.Invites')
)
BEGIN
    CREATE INDEX [IX_Invites_CodeHash] ON [dbo].[Invites]([CodeHash]) WHERE [CodeHash] IS NOT NULL;
END
GO

IF OBJECT_ID('dbo.MarkerReports', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[MarkerReports](
        [Id] INT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        [MarkerId] INT NOT NULL CONSTRAINT [FK_MarkerReports_Marker] FOREIGN KEY REFERENCES [dbo].[Marker]([Id]) ON DELETE CASCADE,
        [ReportText] NVARCHAR(MAX) NOT NULL,
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_MarkerReports_CreatedAt] DEFAULT (SYSUTCDATETIME()),
        [ResolvedAt] DATETIMEOFFSET NULL,
        [ResolvedByUserId] UNIQUEIDENTIFIER NULL
    );
END
GO

IF OBJECT_ID('dbo.UserFeedback', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[UserFeedback](
        [Id] INT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        [Email] NVARCHAR(256) NULL,
        [FeedbackText] NVARCHAR(MAX) NOT NULL,
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_UserFeedback_CreatedAt] DEFAULT (SYSUTCDATETIME()),
        [IsReviewed] BIT NOT NULL CONSTRAINT [DF_UserFeedback_IsReviewed] DEFAULT (0),
        [ReviewedAt] DATETIMEOFFSET NULL,
        [ReviewedByUserId] UNIQUEIDENTIFIER NULL
    );
END
GO
