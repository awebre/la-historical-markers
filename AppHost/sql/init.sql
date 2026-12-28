IF DB_ID('LaHistoricalMarkers') IS NULL
    CREATE DATABASE [LaHistoricalMarkers];
GO

USE [LaHistoricalMarkers];
GO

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

IF NOT EXISTS (SELECT 1 FROM [dbo].[Marker])
BEGIN
    SET IDENTITY_INSERT [dbo].[Marker] ON;

    INSERT INTO [dbo].[Marker] ([Id], [Name], [Description], [Location], [ImageFileName], [IsApproved], [CreatedTimestamp], [Type])
    VALUES
        (1, 'Old State Capitol', 'Built in 1847-1852, this Gothic Revival castle overlooked the Mississippi River and housed the Louisiana Legislature until 1932.', GEOGRAPHY::Point(30.4474, -91.1890, 4326), '11111111-1111-1111-1111-111111111111.png', 1, '2024-01-15T12:00:00+00:00', 'Official'),
        (2, 'USS Kidd Veterans Museum', 'Fletcher-class destroyer DD-661, nicknamed the Pirate of the Pacific, permanently moored on the Mississippi River in Baton Rouge.', GEOGRAPHY::Point(30.4443, -91.1917, 4326), '22222222-2222-2222-2222-222222222222.png', 1, '2024-01-16T12:00:00+00:00', 'Other'),
        (3, 'Jackson Square', 'Historic park in the French Quarter of New Orleans, site of the 1803 Louisiana Purchase transfer ceremony.', GEOGRAPHY::Point(29.9574, -90.0630, 4326), '33333333-3333-3333-3333-333333333333.png', 1, '2024-01-17T12:00:00+00:00', 'Official'),
        (4, 'Skirmish of Boutte Station', 'Union train with sixty men was ambushed here on September 4, 1862 during the Civil War campaign west of New Orleans.', GEOGRAPHY::Point(29.9008, -90.3887, 4326), NULL, 1, '2024-01-18T12:00:00+00:00', 'Official'),
        (5, 'Pending Test Marker', 'A pending marker submission awaiting moderator review via deep link.', GEOGRAPHY::Point(30.4515, -91.1871, 4326), '55555555-5555-5555-5555-555555555555.png', 0, '2024-01-19T12:00:00+00:00', 'Official');

    SET IDENTITY_INSERT [dbo].[Marker] OFF;

    INSERT INTO [dbo].[MarkerPhotos] ([FileGuid], [MarkerId])
    VALUES
        ('11111111-1111-1111-1111-111111111111', 1),
        ('44444444-4444-4444-4444-444444444444', 1),
        ('33333333-3333-3333-3333-333333333333', 3),
        ('55555555-5555-5555-5555-555555555555', 5);

    INSERT INTO [dbo].[OneTimePassword] ([Value])
    VALUES ('local-test-otp');

    DECLARE @otpId INT = SCOPE_IDENTITY();
    INSERT INTO [dbo].[MarkerAccess] ([MarkerId], [OtpId])
    VALUES (5, @otpId);
END
GO
