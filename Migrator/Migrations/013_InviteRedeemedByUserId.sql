IF COL_LENGTH('dbo.Invites', 'RedeemedByUserId') IS NULL
BEGIN
    ALTER TABLE [dbo].[Invites] ADD [RedeemedByUserId] UNIQUEIDENTIFIER NULL
        CONSTRAINT [FK_Invites_RedeemedByUser] FOREIGN KEY REFERENCES [dbo].[Users]([Id]);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('dbo.Invites')
               AND name = 'IX_Invites_RedeemedByUserId')
BEGIN
    CREATE INDEX [IX_Invites_RedeemedByUserId] ON [dbo].[Invites] ([RedeemedByUserId])
        WHERE [RedeemedByUserId] IS NOT NULL;
END
GO
