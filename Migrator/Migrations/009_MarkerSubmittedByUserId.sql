IF COL_LENGTH('dbo.Marker', 'SubmittedByUserId') IS NULL
BEGIN
    ALTER TABLE [dbo].[Marker]
        ADD [SubmittedByUserId] UNIQUEIDENTIFIER NULL;
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.foreign_keys
    WHERE name = 'FK_Marker_SubmittedByUser'
      AND parent_object_id = OBJECT_ID('dbo.Marker')
)
BEGIN
    ALTER TABLE [dbo].[Marker]
        ADD CONSTRAINT [FK_Marker_SubmittedByUser]
        FOREIGN KEY ([SubmittedByUserId]) REFERENCES [dbo].[Users]([Id])
        ON DELETE SET NULL;
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_Marker_SubmittedByUserId'
      AND object_id = OBJECT_ID('dbo.Marker')
)
BEGIN
    CREATE INDEX [IX_Marker_SubmittedByUserId]
        ON [dbo].[Marker]([SubmittedByUserId])
        WHERE [SubmittedByUserId] IS NOT NULL;
END
GO
