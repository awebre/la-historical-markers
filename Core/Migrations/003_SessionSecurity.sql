IF COL_LENGTH('dbo.UserSessions', 'FamilyId') IS NULL
BEGIN
    ALTER TABLE [dbo].[UserSessions]
    ADD [FamilyId] UNIQUEIDENTIFIER NULL;
END
GO

IF COL_LENGTH('dbo.UserSessions', 'ReplacedBySessionId') IS NULL
BEGIN
    ALTER TABLE [dbo].[UserSessions]
    ADD [ReplacedBySessionId] UNIQUEIDENTIFIER NULL;
END
GO

IF COL_LENGTH('dbo.UserSessions', 'AbsoluteExpiresAt') IS NULL
BEGIN
    ALTER TABLE [dbo].[UserSessions]
    ADD [AbsoluteExpiresAt] DATETIMEOFFSET NULL;
END
GO

IF COL_LENGTH('dbo.UserSessions', 'CredentialId') IS NULL
BEGIN
    ALTER TABLE [dbo].[UserSessions]
    ADD [CredentialId] VARBINARY(1024) NULL;
END
GO

UPDATE [dbo].[UserSessions]
SET [FamilyId] = [Id]
WHERE [FamilyId] IS NULL;
GO

UPDATE [dbo].[UserSessions]
SET [AbsoluteExpiresAt] = DATEADD(DAY, 90, [CreatedAt])
WHERE [AbsoluteExpiresAt] IS NULL;
GO

ALTER TABLE [dbo].[UserSessions]
ALTER COLUMN [FamilyId] UNIQUEIDENTIFIER NOT NULL;
GO

ALTER TABLE [dbo].[UserSessions]
ALTER COLUMN [AbsoluteExpiresAt] DATETIMEOFFSET NOT NULL;
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_UserSessions_FamilyId'
      AND object_id = OBJECT_ID('dbo.UserSessions')
)
BEGIN
    CREATE INDEX [IX_UserSessions_FamilyId]
    ON [dbo].[UserSessions]([FamilyId]);
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_UserSessions_UserId_CredentialId'
      AND object_id = OBJECT_ID('dbo.UserSessions')
)
BEGIN
    CREATE INDEX [IX_UserSessions_UserId_CredentialId]
    ON [dbo].[UserSessions]([UserId])
    WHERE [CredentialId] IS NOT NULL;
END
GO
