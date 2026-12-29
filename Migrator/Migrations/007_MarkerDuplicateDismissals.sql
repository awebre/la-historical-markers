IF OBJECT_ID('dbo.MarkerDuplicateDismissals', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[MarkerDuplicateDismissals](
        [MarkerIdA] INT NOT NULL CONSTRAINT [FK_MarkerDuplicateDismissals_MarkerA] FOREIGN KEY REFERENCES [dbo].[Marker]([Id]),
        [MarkerIdB] INT NOT NULL CONSTRAINT [FK_MarkerDuplicateDismissals_MarkerB] FOREIGN KEY REFERENCES [dbo].[Marker]([Id]),
        [DismissedByUserId] UNIQUEIDENTIFIER NULL,
        [CreatedAt] DATETIMEOFFSET NOT NULL CONSTRAINT [DF_MarkerDuplicateDismissals_CreatedAt] DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT [PK_MarkerDuplicateDismissals] PRIMARY KEY ([MarkerIdA], [MarkerIdB]),
        CONSTRAINT [CK_MarkerDuplicateDismissals_Ordered] CHECK ([MarkerIdA] < [MarkerIdB])
    );
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_MarkerDuplicateDismissals_MarkerIdB'
      AND object_id = OBJECT_ID('dbo.MarkerDuplicateDismissals')
)
BEGIN
    CREATE INDEX [IX_MarkerDuplicateDismissals_MarkerIdB]
        ON [dbo].[MarkerDuplicateDismissals]([MarkerIdB]);
END
GO
