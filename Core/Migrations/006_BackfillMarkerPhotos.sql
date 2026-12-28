;WITH LegacyPhotos AS (
    SELECT
        m.[Id] AS [MarkerId],
        LOWER(
            CASE
                WHEN RIGHT(LOWER(LTRIM(RTRIM(m.[ImageFileName]))), 4) = '.png'
                    THEN LEFT(LTRIM(RTRIM(m.[ImageFileName])), LEN(LTRIM(RTRIM(m.[ImageFileName]))) - 4)
                ELSE LTRIM(RTRIM(m.[ImageFileName]))
            END
        ) AS [CleanGuid]
    FROM [dbo].[Marker] m
    WHERE m.[ImageFileName] IS NOT NULL
      AND LEN(LTRIM(RTRIM(m.[ImageFileName]))) > 0
),
ValidUniqueLegacy AS (
    SELECT
        lp.[MarkerId],
        lp.[CleanGuid],
        ROW_NUMBER() OVER (PARTITION BY lp.[CleanGuid] ORDER BY lp.[MarkerId]) AS [RowNum]
    FROM LegacyPhotos lp
    WHERE TRY_CAST(lp.[CleanGuid] AS UNIQUEIDENTIFIER) IS NOT NULL
)
INSERT INTO [dbo].[MarkerPhotos] ([FileGuid], [MarkerId])
SELECT v.[CleanGuid], v.[MarkerId]
FROM ValidUniqueLegacy v
WHERE v.[RowNum] = 1
  AND NOT EXISTS (
      SELECT 1
      FROM [dbo].[MarkerPhotos] mp
      WHERE LOWER(mp.[FileGuid]) = v.[CleanGuid]
  );
GO
