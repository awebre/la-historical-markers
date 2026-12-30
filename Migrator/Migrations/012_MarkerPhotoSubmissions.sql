-- Community photo submissions + moderation metadata on MarkerPhotos
IF COL_LENGTH('dbo.MarkerPhotos', 'IsApproved') IS NULL
BEGIN
    ALTER TABLE [dbo].[MarkerPhotos]
        ADD [IsApproved] BIT NOT NULL
            CONSTRAINT [DF_MarkerPhotos_IsApproved] DEFAULT (1);
END
GO

IF COL_LENGTH('dbo.MarkerPhotos', 'SubmittedByUserId') IS NULL
BEGIN
    ALTER TABLE [dbo].[MarkerPhotos]
        ADD [SubmittedByUserId] UNIQUEIDENTIFIER NULL
            CONSTRAINT [FK_MarkerPhotos_SubmittedByUser]
                FOREIGN KEY REFERENCES [dbo].[Users]([Id]) ON DELETE SET NULL;
END
GO

IF COL_LENGTH('dbo.MarkerPhotos', 'CreatedAtUtc') IS NULL
BEGIN
    ALTER TABLE [dbo].[MarkerPhotos]
        ADD [CreatedAtUtc] DATETIMEOFFSET NOT NULL
            CONSTRAINT [DF_MarkerPhotos_CreatedAtUtc] DEFAULT (SYSUTCDATETIME());
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_MarkerPhotos_Pending'
      AND object_id = OBJECT_ID('dbo.MarkerPhotos')
)
BEGIN
    CREATE INDEX [IX_MarkerPhotos_Pending]
        ON [dbo].[MarkerPhotos]([IsApproved], [CreatedAtUtc] DESC)
        WHERE [IsApproved] = 0;
END
GO

-- Allow photo_approved and photo_rejected in SubmissionOutcomes
IF EXISTS (
    SELECT 1
    FROM sys.check_constraints
    WHERE name = 'CK_SubmissionOutcomes_Outcome'
      AND parent_object_id = OBJECT_ID('dbo.SubmissionOutcomes')
)
BEGIN
    ALTER TABLE [dbo].[SubmissionOutcomes]
        DROP CONSTRAINT [CK_SubmissionOutcomes_Outcome];
END
GO

IF OBJECT_ID('dbo.SubmissionOutcomes', 'U') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1
       FROM sys.check_constraints
       WHERE name = 'CK_SubmissionOutcomes_Outcome'
         AND parent_object_id = OBJECT_ID('dbo.SubmissionOutcomes')
   )
BEGIN
    ALTER TABLE [dbo].[SubmissionOutcomes]
        ADD CONSTRAINT [CK_SubmissionOutcomes_Outcome]
            CHECK ([Outcome] IN ('merged', 'removed', 'photo_approved', 'photo_rejected'));
END
GO
