IF COL_LENGTH('dbo.DevicePushTokens', 'NotifySubmissionUpdates') IS NULL
BEGIN
    ALTER TABLE [dbo].[DevicePushTokens]
        ADD [NotifySubmissionUpdates] BIT NOT NULL
            CONSTRAINT [DF_DevicePushTokens_NotifySubmissionUpdates] DEFAULT (1);
END
GO

IF OBJECT_ID('dbo.SubmissionOutcomes', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[SubmissionOutcomes](
        [Id] BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT [PK_SubmissionOutcomes] PRIMARY KEY,
        [UserId] UNIQUEIDENTIFIER NOT NULL CONSTRAINT [FK_SubmissionOutcomes_Users] FOREIGN KEY REFERENCES [dbo].[Users]([Id]) ON DELETE CASCADE,
        [OriginalMarkerId] INT NOT NULL,
        [MarkerName] NVARCHAR(256) NOT NULL,
        [Outcome] VARCHAR(32) NOT NULL,
        [TargetMarkerId] INT NULL,
        [TargetMarkerName] NVARCHAR(256) NULL,
        [ModeratorNote] NVARCHAR(500) NULL,
        [DismissedAt] DATETIMEOFFSET NULL,
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_SubmissionOutcomes_CreatedAt] DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT [CK_SubmissionOutcomes_Outcome] CHECK ([Outcome] IN ('merged', 'removed'))
    );
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_SubmissionOutcomes_UserId_CreatedAt'
      AND object_id = OBJECT_ID('dbo.SubmissionOutcomes')
)
BEGIN
    CREATE INDEX [IX_SubmissionOutcomes_UserId_CreatedAt]
        ON [dbo].[SubmissionOutcomes]([UserId], [CreatedAt] DESC)
        WHERE [DismissedAt] IS NULL;
END
GO
