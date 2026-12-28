IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'IX_AuthChallenges_ExpiresAt'
      AND object_id = OBJECT_ID('dbo.AuthChallenges')
)
BEGIN
    CREATE INDEX [IX_AuthChallenges_ExpiresAt]
    ON [dbo].[AuthChallenges]([ExpiresAt]);
END
GO
