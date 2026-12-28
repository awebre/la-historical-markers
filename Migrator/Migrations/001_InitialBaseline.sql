IF OBJECT_ID('dbo.Marker', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[Marker](
        [Id] INT IDENTITY(1,1) PRIMARY KEY,
        [Name] VARCHAR(256) NOT NULL,
        [Description] NVARCHAR(MAX) NOT NULL,
        [Location] GEOGRAPHY NOT NULL,
        [ImageFileName] VARCHAR(MAX) NULL,
        [IsApproved] BIT NOT NULL,
        [CreatedTimestamp] DATETIMEOFFSET NOT NULL,
        [Type] VARCHAR(256) NOT NULL
    );
END
GO

IF OBJECT_ID('dbo.MarkerPhotos', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[MarkerPhotos](
        [Id] INT IDENTITY(1,1) NOT NULL CONSTRAINT [PK_MarkerPhotos] PRIMARY KEY,
        [FileGuid] NVARCHAR(50) NOT NULL,
        [MarkerId] INT NOT NULL CONSTRAINT [FK_MarkerPhotos_Marker] FOREIGN KEY REFERENCES [dbo].[Marker]([Id])
    );
END
GO

IF NOT EXISTS (
    SELECT 1
    FROM sys.indexes
    WHERE name = 'UX_FileGuid'
      AND object_id = OBJECT_ID('dbo.MarkerPhotos')
)
BEGIN
    CREATE UNIQUE INDEX [UX_FileGuid] ON [dbo].[MarkerPhotos]([FileGuid]);
END
GO

IF OBJECT_ID('dbo.OneTimePassword', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[OneTimePassword](
        [Id] INT IDENTITY(1,1) PRIMARY KEY,
        [Value] VARCHAR(125) NOT NULL
    );
END
GO

IF OBJECT_ID('dbo.MarkerAccess', 'U') IS NULL
BEGIN
    CREATE TABLE [dbo].[MarkerAccess](
        [Id] INT IDENTITY(1,1) PRIMARY KEY,
        [MarkerId] INT NOT NULL FOREIGN KEY REFERENCES [dbo].[Marker]([Id]),
        [OtpId] INT NOT NULL FOREIGN KEY REFERENCES [dbo].[OneTimePassword]([Id])
    );
END
GO
