IF COL_LENGTH('dbo.OneTimePassword', 'ExpiresAt') IS NULL
BEGIN
    ALTER TABLE [dbo].[OneTimePassword]
    ADD [ExpiresAt] DATETIMEOFFSET NULL;
END
GO

UPDATE [dbo].[OneTimePassword]
SET [ExpiresAt] = DATEADD(DAY, 7, SYSUTCDATETIME())
WHERE [ExpiresAt] IS NULL;
GO
