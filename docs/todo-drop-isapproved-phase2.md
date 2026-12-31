# Marker status rollout

Drain legacy approval writers before applying 014. Its consistency check rejects writes that change only IsApproved. For overlapping deployments, defer that check until all writers dual-write.

In Phase 2 switch marker reads to ModerationStatus, remove the consistency check and legacy dependencies, retire dual writes, then drop dbo.Marker.IsApproved. Keep the mobile IsApproved response field derived from status. MarkerPhotos has its own approval flag.
