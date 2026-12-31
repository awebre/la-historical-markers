IF COL_LENGTH('dbo.Marker', 'ModerationStatus') IS NULL
    ALTER TABLE dbo.Marker ADD ModerationStatus nvarchar(20) NOT NULL CONSTRAINT DF_Marker_ModerationStatus DEFAULT ('Pending');
IF COL_LENGTH('dbo.Marker', 'RejectionReason') IS NULL
    ALTER TABLE dbo.Marker ADD RejectionReason nvarchar(500) NULL;
IF COL_LENGTH('dbo.Marker', 'RejectedAt') IS NULL
    ALTER TABLE dbo.Marker ADD RejectedAt datetimeoffset NULL;
IF COL_LENGTH('dbo.Marker', 'RejectedByUserId') IS NULL
    ALTER TABLE dbo.Marker ADD RejectedByUserId uniqueidentifier NULL;
IF COL_LENGTH('dbo.Marker', 'ResubmittedAt') IS NULL
    ALTER TABLE dbo.Marker ADD ResubmittedAt datetimeoffset NULL;
GO

UPDATE dbo.Marker
SET ModerationStatus = CASE WHEN IsApproved = 1 THEN 'Approved' ELSE 'Pending' END
WHERE ModerationStatus NOT IN ('Pending', 'Approved', 'Rejected')
   OR (IsApproved = 1 AND ModerationStatus <> 'Approved');

IF OBJECT_ID('dbo.CK_Marker_ModerationStatus_IsApproved', 'C') IS NULL
    ALTER TABLE dbo.Marker ADD CONSTRAINT CK_Marker_ModerationStatus_IsApproved
        CHECK ((IsApproved = 1 AND ModerationStatus = 'Approved')
            OR (IsApproved = 0 AND ModerationStatus IN ('Pending', 'Rejected')));

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID('dbo.Marker') AND name = 'IX_Marker_ModerationStatus')
    CREATE INDEX IX_Marker_ModerationStatus ON dbo.Marker(ModerationStatus)
        WHERE ModerationStatus IN ('Pending', 'Rejected');

IF OBJECT_ID('dbo.CK_SubmissionOutcomes_Outcome', 'C') IS NOT NULL
    ALTER TABLE dbo.SubmissionOutcomes DROP CONSTRAINT CK_SubmissionOutcomes_Outcome;
ALTER TABLE dbo.SubmissionOutcomes ADD CONSTRAINT CK_SubmissionOutcomes_Outcome
    CHECK (Outcome IN ('merged', 'removed', 'photo_approved', 'photo_rejected', 'rejected'));
GO
