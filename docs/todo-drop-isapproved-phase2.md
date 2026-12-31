# Marker status rollout

Migration 014 allows legacy writers and rollbacks to update only `IsApproved`. Keep dual writes in the new backend during this window.

Before Phase 2, retire the legacy Azure Functions app (`la-historical-markers-prod.azurewebsites.net`) and drain all other legacy writers, including rollback deployments.

Run this idempotent repair before adding any consistency CHECK constraint or dropping `IsApproved`. Approval wins when the flags disagree. Unapproved rejections stay rejected.

```sql
UPDATE dbo.Marker
SET ModerationStatus = CASE
    WHEN IsApproved = 1 THEN 'Approved'
    WHEN ModerationStatus = 'Rejected' THEN 'Rejected'
    ELSE 'Pending'
END
WHERE (IsApproved = 1 AND ModerationStatus <> 'Approved')
   OR (IsApproved = 0 AND ModerationStatus NOT IN ('Pending', 'Rejected'));
```

In Phase 2, switch marker reads to `ModerationStatus`, remove any temporary consistency check and legacy dependencies, retire dual writes, then drop `dbo.Marker.IsApproved`. Keep the mobile `IsApproved` response field derived from status. MarkerPhotos has its own approval flag.
