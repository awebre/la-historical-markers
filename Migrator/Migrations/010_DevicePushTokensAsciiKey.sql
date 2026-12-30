IF EXISTS (
    SELECT 1
    FROM sys.columns c
    WHERE c.object_id = OBJECT_ID('dbo.DevicePushTokens')
      AND c.name = 'Token'
      AND TYPE_NAME(c.user_type_id) = 'nvarchar'
)
BEGIN
    DECLARE @pkName SYSNAME;
    SELECT @pkName = kc.name
    FROM sys.key_constraints kc
    WHERE kc.parent_object_id = OBJECT_ID('dbo.DevicePushTokens')
      AND kc.type = 'PK';

    IF @pkName IS NOT NULL
    BEGIN
        DECLARE @dropSql NVARCHAR(MAX) = N'ALTER TABLE [dbo].[DevicePushTokens] DROP CONSTRAINT ' + QUOTENAME(@pkName) + N';';
        EXEC sp_executesql @dropSql;
    END

    ALTER TABLE [dbo].[DevicePushTokens]
        ALTER COLUMN [Token] VARCHAR(512) NOT NULL;

    ALTER TABLE [dbo].[DevicePushTokens]
        ADD CONSTRAINT [PK_DevicePushTokens] PRIMARY KEY ([Token]);
END
GO
