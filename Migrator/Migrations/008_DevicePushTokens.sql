IF OBJECT_ID('dbo.DevicePushTokens', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[DevicePushTokens](
        [Token] NVARCHAR(512) NOT NULL CONSTRAINT [PK_DevicePushTokens] PRIMARY KEY,
        [UserId] UNIQUEIDENTIFIER NOT NULL CONSTRAINT [FK_DevicePushTokens_Users] FOREIGN KEY REFERENCES [dbo].[Users]([Id]) ON DELETE CASCADE,
        [Platform] VARCHAR(16) NOT NULL,
        [DeviceLabel] NVARCHAR(128) NULL,
        [NotifyPendingMarkers] BIT NOT NULL CONSTRAINT [DF_DevicePushTokens_NotifyPendingMarkers] DEFAULT (1),
        [NotifyReports] BIT NOT NULL CONSTRAINT [DF_DevicePushTokens_NotifyReports] DEFAULT (1),
        [NotifyFeedback] BIT NOT NULL CONSTRAINT [DF_DevicePushTokens_NotifyFeedback] DEFAULT (1),
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_DevicePushTokens_CreatedAt] DEFAULT (SYSUTCDATETIME()),
        [UpdatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_DevicePushTokens_UpdatedAt] DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT [CK_DevicePushTokens_Platform] CHECK ([Platform] IN ('ios', 'android'))
    );
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_DevicePushTokens_UserId'
      AND object_id = OBJECT_ID('dbo.DevicePushTokens')
)
BEGIN
    CREATE INDEX [IX_DevicePushTokens_UserId]
        ON [dbo].[DevicePushTokens]([UserId]);
END
GO
