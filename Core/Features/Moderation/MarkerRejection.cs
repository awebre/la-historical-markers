using System;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using Dapper;
using LaHistoricalMarkers.Core.Features.FileStorage;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Notifications;
using Microsoft.Data.SqlClient;

namespace LaHistoricalMarkers.Core.Features.Moderation;

public sealed class RejectMarkerRequest
{
    public int Id { get; set; }
    public string? ModeratorNote { get; set; }
}

public sealed class ResubmitMarkerRequest
{
    public int Id { get; set; }
    public string Name { get; set; } = "";
    public string Description { get; set; } = "";
    public decimal Latitude { get; set; }
    public decimal Longitude { get; set; }
    public MarkerType Type { get; set; }
    public List<string>? PhotoGuids { get; set; }
}

public sealed class PriorRejectionMatchDto
{
    public int Id { get; set; }
    public string Name { get; set; } = "";
    public double DistanceMeters { get; set; }
    public string MatchReason { get; set; } = "";
    public string? RejectionReason { get; set; }
    public DateTimeOffset? RejectedAt { get; set; }
    public string? ImageFileName { get; set; }
}

public enum TransitionError { Missing, Forbidden, Conflict, InvalidPhoto }

public partial class ModerationService
{
    private static Task<MarkerTransitionRow?> LockMarkerAsync(SqlConnection db, System.Data.IDbTransaction tx, int id) =>
        db.QuerySingleOrDefaultAsync<MarkerTransitionRow>("""
            SELECT Name, SubmittedByUserId, ModerationStatus, ImageFileName, IsApproved
            FROM dbo.Marker WITH (UPDLOCK, HOLDLOCK) WHERE Id = @id
            """, new { id }, tx);

    public async Task<(MarkerDto? Marker, TransitionError? Error, SubmissionStatusUpdateQueueMessage? Notification)>
        RejectAsync(int id, Guid actor, string? note, CancellationToken ct)
    {
        await using var db = GetConnection();
        await db.OpenAsync(ct);
        await using var tx = await db.BeginTransactionAsync(ct);
        var marker = await LockMarkerAsync(db, tx, id);
        if (marker is null) return (null, TransitionError.Missing, null);
        if (marker.ModerationStatus != "Pending") return (null, TransitionError.Conflict, null);

        var cleanNote = SubmissionOutcomeService.NormalizeModeratorNote(note);
        await db.ExecuteAsync("""
            UPDATE dbo.Marker SET IsApproved = 0, ModerationStatus = 'Rejected',
                RejectionReason = @cleanNote, RejectedAt = SYSUTCDATETIME(), RejectedByUserId = @actor
            WHERE Id = @id
            """, new { id, cleanNote, actor }, tx);
        await authService.RevokeOtpsForMarkerAsync(id, tx);
        SubmissionStatusUpdateQueueMessage? notification = null;
        if (marker.SubmittedByUserId is Guid owner)
        {
            await SubmissionOutcomeService.RecordOutcomeInTransactionAsync(db, tx, owner, id,
                marker.Name ?? "", "rejected", moderatorNote: cleanNote);
            if (owner != actor)
                notification = new SubmissionStatusUpdateQueueMessage
                {
                    RecipientUserId = owner, MarkerId = id, MarkerName = marker.Name ?? "",
                    Kind = SubmissionStatusUpdateQueueMessage.KindRejected, ModeratorNote = cleanNote
                };
        }

        var result = await GetMarkerByIdRequestHandler.ReadAsync(db,
            new GetMarkerByIdRequest { Id = id, IncludeSubmitterInfo = true }, tx);
        await tx.CommitAsync(ct);
        return (result, null, notification);
    }

    public async Task<List<PriorRejectionMatchDto>?> PriorRejectionsAsync(int id, CancellationToken ct)
    {
        await using var db = GetConnection();
        await db.OpenAsync(ct);
        var title = await db.QuerySingleOrDefaultAsync<string>("SELECT COALESCE(Name, '') FROM dbo.Marker WHERE Id = @id", new { id });
        if (title is null) return null;
        var rows = await db.QueryAsync<PriorRejectionMatchDto>("""
            SELECT r.Id, r.Name, r.ImageFileName, r.RejectionReason, r.RejectedAt,
                   r.Location.STDistance(t.Location) AS DistanceMeters
            FROM dbo.Marker r CROSS JOIN dbo.Marker t
            WHERE t.Id = @id AND r.Id <> @id AND r.ModerationStatus = 'Rejected'
            """, new { id });
        var key = DuplicateDetectionEngine.NormalizeExactKey(title);
        var tokens = DuplicateDetectionEngine.NormalizeTokens(title);
        var matches = new List<PriorRejectionMatchDto>();
        foreach (var row in rows)
        {
            var similar = DuplicateDetectionEngine.CompareTitle(key, tokens, row.Name).Score >=
                DuplicateDetectionEngine.SimilarTitleThreshold;
            if (!similar && row.DistanceMeters > 500) continue;
            row.MatchReason = row.DistanceMeters > 500 ? "Similar title" :
                similar ? "Nearby & similar title" : row.DistanceMeters < 1 ? "Same location" : "Nearby";
            matches.Add(row);
        }
        return matches.OrderBy(m => m.DistanceMeters).ThenByDescending(m => m.RejectedAt).Take(10).ToList();
    }

    public async Task<(MarkerDto? Marker, TransitionError? Error)> ResubmitAsync(
        ResubmitMarkerRequest request, Guid owner, ImageStorageService storage, CancellationToken ct)
    {
        var id = request.Id;
        var removed = new HashSet<Guid>();
        await using var db = GetConnection();
        await db.OpenAsync(ct);
        await using var tx = await db.BeginTransactionAsync(ct);
        var marker = await LockMarkerAsync(db, tx, id);
        if (marker is null) return (null, TransitionError.Missing);
        if (marker.SubmittedByUserId != owner) return (null, TransitionError.Forbidden);
        if (marker.ModerationStatus != "Rejected") return (null, TransitionError.Conflict);

        var image = marker.ImageFileName;
        if (request.PhotoGuids is { } rawPhotos)
        {
            var photos = new List<Guid>();
            if (rawPhotos.Count > SubmitMarkerRequestHandler.MaxPhotosPerMarker)
                return (null, TransitionError.InvalidPhoto);
            foreach (var raw in rawPhotos)
            {
                if (!Guid.TryParse(raw, out var guid) || guid == Guid.Empty || photos.Contains(guid) ||
                    !await storage.ExistsAsync(guid, ct))
                    return (null, TransitionError.InvalidPhoto);
                photos.Add(guid);
            }

            // Leave pending community contributions in their own moderation queue.
            var previous = await db.QueryAsync<string>(
                "SELECT FileGuid FROM dbo.MarkerPhotos WHERE MarkerId = @id AND IsApproved = 1", new { id }, tx);
            foreach (var raw in previous.Append(image))
                if (TryParsePhotoGuid(raw, out var guid) && !photos.Contains(guid)) removed.Add(guid);

            await db.ExecuteAsync("DELETE FROM dbo.MarkerPhotos WHERE MarkerId = @id AND IsApproved = 1", new { id }, tx);
            foreach (var guid in photos)
            {
                if (await IsReferencedAsync(db, tx, guid, id)) return (null, TransitionError.InvalidPhoto);
                await db.ExecuteAsync("""
                    INSERT dbo.MarkerPhotos (FileGuid, MarkerId, IsApproved, SubmittedByUserId)
                    VALUES (@file, @id, 1, @owner)
                    """, new { file = guid.ToString("D"), id, owner }, tx);
            }
            image = photos.Count == 0 ? null : $"{photos[0]:D}.png";
        }

        await db.ExecuteAsync("""
            UPDATE dbo.Marker SET Name = @Name, Description = @Description,
                Location = geography::Point(@Latitude, @Longitude, 4326), Type = @type,
                ImageFileName = @image, IsApproved = 0, ModerationStatus = 'Pending',
                ResubmittedAt = SYSUTCDATETIME()
            WHERE Id = @id;
            UPDATE dbo.SubmissionOutcomes SET DismissedAt = SYSUTCDATETIME()
            WHERE UserId = @owner AND OriginalMarkerId = @id AND Outcome = 'rejected' AND DismissedAt IS NULL;
            """, new { request.Name, request.Description, request.Latitude, request.Longitude,
                type = request.Type.ToString(), image, id, owner }, tx);
        var result = await GetMarkerByIdRequestHandler.ReadAsync(db,
            new GetMarkerByIdRequest { Id = id, ViewerId = owner }, tx);
        await tx.CommitAsync(ct);
        foreach (var guid in removed)
        {
            try
            {
                if (!await IsReferencedAsync(db, null, guid, null)) await storage.Delete(guid);
            }
            catch
            {
                // Blob cleanup is best effort once the submission has committed.
            }
        }
        return (result, null);
    }

    private static async Task<bool> IsReferencedAsync(SqlConnection db, System.Data.IDbTransaction? tx,
        Guid guid, int? excludedMarkerId) =>
        await db.ExecuteScalarAsync<int>("""
            SELECT CASE WHEN EXISTS (SELECT 1 FROM dbo.MarkerPhotos WHERE FileGuid IN @forms)
                OR EXISTS (SELECT 1 FROM dbo.Marker WHERE ImageFileName IN @forms
                    AND (@excludedMarkerId IS NULL OR Id <> @excludedMarkerId))
                THEN 1 ELSE 0 END
            """, new { forms = new[] { $"{guid:D}", $"{guid:N}", $"{guid:D}.png", $"{guid:N}.png" }, excludedMarkerId }, tx) == 1;
}
