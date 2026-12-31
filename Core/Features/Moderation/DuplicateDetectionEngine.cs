using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Text;
using LaHistoricalMarkers.Core.Features.Markers;

namespace LaHistoricalMarkers.Core.Features.Moderation;

public static class DuplicateDetectionEngine
{
    private const double EarthRadiusMeters = 6_371_000.0;
    private const double MetersPerFoot = 0.3048;
    private const double MetersPerMile = 1609.344;

    // Stopwords common on Louisiana historical marker plaques that should not inflate similarity.
    // Deliberately excludes differentiating words like "old", "new", and "state" ("Old State Capitol" vs "New State Capitol").
    private static readonly HashSet<string> Stopwords = new(StringComparer.Ordinal)
    {
        "the", "and", "for", "with", "from", "that", "this", "was", "were", "are", "been",
        "here", "near", "site", "marker", "historical", "historic", "louisiana",
        "parish", "highway", "road", "street", "avenue", "built", "erected",
        "dedicated", "placed", "department", "culture", "recreation", "tourism", "inc",
        "its", "his", "her", "their", "into", "over", "under", "about", "after", "before",
    };

    public static (int A, int B) CanonicalPair(int id1, int id2)
        => id1 < id2 ? (id1, id2) : (id2, id1);

    public static double DistanceMeters(double lat1, double lng1, double lat2, double lng2)
    {
        var dLat = (lat2 - lat1) * Math.PI / 180.0;
        var dLng = (lng2 - lng1) * Math.PI / 180.0;
        var rLat1 = lat1 * Math.PI / 180.0;
        var rLat2 = lat2 * Math.PI / 180.0;

        var sinLat = Math.Sin(dLat / 2.0);
        var sinLng = Math.Sin(dLng / 2.0);
        var a = sinLat * sinLat + Math.Cos(rLat1) * Math.Cos(rLat2) * sinLng * sinLng;
        var c = 2.0 * Math.Atan2(Math.Sqrt(a), Math.Sqrt(Math.Max(0.0, 1.0 - a)));
        return EarthRadiusMeters * c;
    }

    public static string FormatDistanceShort(double meters)
    {
        if (!double.IsFinite(meters) || meters < 0.0) return "Nearby";
        var feet = meters / MetersPerFoot;
        if (feet < 10.0) return "Same spot";
        if (feet < 1000.0) return $"{(int)Math.Round(feet)} ft away";
        var miles = meters / MetersPerMile;
        var tenths = Math.Round(miles * 10.0) / 10.0;
        return tenths < 10.0
            ? $"{tenths.ToString("0.0", CultureInfo.InvariantCulture)} mi away"
            : $"{(int)Math.Round(miles)} mi away";
    }

    public static string FoldDiacritics(string? text)
    {
        if (string.IsNullOrEmpty(text)) return string.Empty;
        var normalized = text.Normalize(NormalizationForm.FormD);
        var sb = new StringBuilder(normalized.Length);
        foreach (var ch in normalized)
        {
            var cat = CharUnicodeInfo.GetUnicodeCategory(ch);
            if (cat == UnicodeCategory.NonSpacingMark) continue;
            var lower = char.ToLowerInvariant(ch);
            if (lower == '\u0153') // œ
            {
                sb.Append("oe");
            }
            else if (lower == '\u00E6') // æ
            {
                sb.Append("ae");
            }
            else
            {
                sb.Append(lower);
            }
        }
        return sb.ToString();
    }

    public static HashSet<string> NormalizeTokens(string? text)
    {
        var tokens = new HashSet<string>(StringComparer.Ordinal);
        if (string.IsNullOrWhiteSpace(text)) return tokens;

        var folded = FoldDiacritics(text);
        var current = new StringBuilder();

        void Flush()
        {
            if (current.Length >= 3)
            {
                var word = current.ToString();
                if (!Stopwords.Contains(word))
                {
                    tokens.Add(word);
                }
            }
            current.Clear();
        }

        foreach (var ch in folded)
        {
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9'))
            {
                current.Append(ch);
            }
            else
            {
                Flush();
            }
        }
        Flush();
        return tokens;
    }

    public static string NormalizeExactKey(string? text)
    {
        if (string.IsNullOrWhiteSpace(text)) return string.Empty;
        var folded = FoldDiacritics(text);
        var sb = new StringBuilder(folded.Length);
        foreach (var ch in folded)
        {
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9'))
            {
                sb.Append(ch);
            }
        }
        return sb.ToString();
    }

    public static double TokenSimilarity(HashSet<string> ta, HashSet<string> tb)
    {
        if (ta.Count == 0 || tb.Count == 0) return 0.0;
        var inter = 0;
        foreach (var t in ta)
        {
            if (tb.Contains(t)) inter++;
        }
        if (inter == 0) return 0.0;

        var union = ta.Count + tb.Count - inter;
        var jaccard = (double)inter / union;
        var minSize = Math.Min(ta.Count, tb.Count);
        var containment = minSize >= 2 ? ((double)inter / minSize) * 0.85 : 0.0;
        return Math.Clamp(Math.Max(jaccard, containment), 0.0, 1.0);
    }

    internal const double SimilarTitleThreshold = 0.45;

    internal static (bool Exact, double Score) CompareTitle(string key, HashSet<string> tokens, string name)
    {
        var exact = key.Length >= 4 && key == NormalizeExactKey(name);
        return (exact, exact ? 1.0 : TokenSimilarity(tokens, NormalizeTokens(name)));
    }

    public static List<DuplicateCandidateDto> FindCandidatesForMarker(
        int targetId,
        string targetName,
        string targetDescription,
        double targetLatitude,
        double targetLongitude,
        IReadOnlyList<MarkerDto> approvedMarkers,
        IReadOnlySet<(int A, int B)>? dismissedPairs = null,
        string? ocrText = null,
        double maxProximityMeters = 300.0,
        int maxResults = 6)
    {
        var targetNameKey = NormalizeExactKey(targetName);
        var targetNameTokens = NormalizeTokens(targetName);
        var combinedTarget = $"{targetName} {targetDescription} {ocrText ?? string.Empty}";
        var targetCombinedTokens = NormalizeTokens(combinedTarget);
        var ocrTokens = string.IsNullOrWhiteSpace(ocrText) ? null : NormalizeTokens(ocrText);

        var candidates = new List<(int Rank, double Dist, DuplicateCandidateDto Dto)>();

        foreach (var existing in approvedMarkers)
        {
            if (existing.Id == targetId) continue;
            if (dismissedPairs is not null && dismissedPairs.Contains(CanonicalPair(targetId, existing.Id)))
            {
                continue;
            }

            var dist = DistanceMeters(
                targetLatitude,
                targetLongitude,
                (double)existing.Latitude,
                (double)existing.Longitude);

            var (exactName, nameSim) = CompareTitle(targetNameKey, targetNameTokens, existing.Name);

            // Fast reject if far away and neither name nor OCR could match
            if (dist > maxProximityMeters && !exactName && nameSim < 0.35 && ocrTokens is null)
            {
                continue;
            }

            var existingCombinedTokens = NormalizeTokens($"{existing.Name} {existing.Description}");
            var textSim = TokenSimilarity(targetCombinedTokens, existingCombinedTokens);
            var ocrSim = ocrTokens is not null ? TokenSimilarity(ocrTokens, existingCombinedTokens) : 0.0;

            string? confidence = null;
            int rank = 3;

            if ((dist <= 75.0 && (nameSim >= SimilarTitleThreshold || textSim >= 0.40 || ocrSim >= 0.35))
                || (exactName && dist <= 5_000.0)
                || (ocrSim >= 0.50 && dist <= 2_500.0)
                || dist <= 25.0)
            {
                confidence = "HIGH";
                rank = 0;
            }
            else if ((dist <= 180.0 && (nameSim >= 0.35 || textSim >= 0.30 || ocrSim >= 0.30))
                || (ocrSim >= 0.35 && dist <= 2_500.0)
                || dist <= 60.0
                || (nameSim >= 0.72 && dist <= 10_000.0)
                || (ocrSim >= 0.45 && dist <= 10_000.0))
            {
                confidence = "MEDIUM";
                rank = 1;
            }
            else if (dist <= maxProximityMeters)
            {
                confidence = "LOW";
                rank = 2;
            }

            if (confidence is null) continue;

            var reasons = new List<string>(3) { FormatDistanceShort(dist) };
            if (exactName)
            {
                reasons.Add("Exact same name");
            }
            else if (nameSim >= SimilarTitleThreshold)
            {
                reasons.Add("Similar title");
            }
            if (ocrSim >= 0.35)
            {
                reasons.Add("Photo text matches plaque");
            }
            else if (textSim >= 0.40 && !exactName && nameSim < 0.45)
            {
                reasons.Add("Matching inscription text");
            }

            candidates.Add((rank, dist, new DuplicateCandidateDto
            {
                Marker = existing,
                DistanceMeters = dist,
                NameSimilarity = nameSim,
                TextSimilarity = Math.Max(textSim, ocrSim),
                Confidence = confidence,
                Reason = string.Join(" • ", reasons),
            }));
        }

        return candidates
            .OrderBy(c => c.Rank)
            .ThenBy(c => c.Dist)
            .Take(maxResults)
            .Select(c => c.Dto)
            .ToList();
    }

    public static List<DuplicatePairDto> FindDuplicatePairs(
        IReadOnlyList<MarkerDto> approvedMarkers,
        IReadOnlySet<(int A, int B)> dismissedPairs,
        bool includeDismissed = false,
        double maxProximityMeters = 200.0,
        int maxResults = 50)
    {
        if (approvedMarkers.Count < 2) return new List<DuplicatePairDto>();

        var nameTokens = new HashSet<string>[approvedMarkers.Count];
        var descTokens = new HashSet<string>[approvedMarkers.Count];
        var exactNames = new string[approvedMarkers.Count];
        var lats = new double[approvedMarkers.Count];
        var lngs = new double[approvedMarkers.Count];

        for (var i = 0; i < approvedMarkers.Count; i++)
        {
            var m = approvedMarkers[i];
            nameTokens[i] = NormalizeTokens(m.Name);
            descTokens[i] = NormalizeTokens($"{m.Name} {m.Description}");
            exactNames[i] = NormalizeExactKey(m.Name);
            lats[i] = (double)m.Latitude;
            lngs[i] = (double)m.Longitude;
        }

        var pairs = new List<(bool Dismissed, int Rank, double Dist, DuplicatePairDto Dto)>();

        for (var i = 0; i < approvedMarkers.Count; i++)
        {
            var a = approvedMarkers[i];
            for (var j = i + 1; j < approvedMarkers.Count; j++)
            {
                var b = approvedMarkers[j];
                if (a.Id == b.Id) continue;

                var key = CanonicalPair(a.Id, b.Id);
                var isDismissed = dismissedPairs.Contains(key);
                if (isDismissed && !includeDismissed) continue;

                var dist = DistanceMeters(lats[i], lngs[i], lats[j], lngs[j]);
                var exactName = exactNames[i].Length >= 4 && exactNames[i] == exactNames[j];
                var nameSim = exactName ? 1.0 : TokenSimilarity(nameTokens[i], nameTokens[j]);

                if (dist > maxProximityMeters && !exactName && nameSim < 0.65)
                {
                    continue;
                }

                var descSim = TokenSimilarity(descTokens[i], descTokens[j]);

                string? confidence = null;
                int rank = 3;

                if ((dist <= 75.0 && (exactName || nameSim >= SimilarTitleThreshold || descSim >= 0.45))
                    || (exactName && dist <= 5_000.0)
                    || (descSim >= 0.65 && dist <= 2_500.0)
                    || dist <= 25.0)
                {
                    confidence = "HIGH";
                    rank = 0;
                }
                else if ((dist <= maxProximityMeters && (nameSim >= 0.35 || descSim >= 0.35))
                    || dist <= 50.0
                    || (nameSim >= 0.75 && dist <= 10_000.0))
                {
                    confidence = "MEDIUM";
                    rank = 1;
                }
                else if (dist <= 120.0)
                {
                    confidence = "LOW";
                    rank = 2;
                }

                if (confidence is null) continue;

                var reasons = new List<string>(3) { FormatDistanceShort(dist) };
                if (exactName)
                {
                    reasons.Add("Exact same name");
                }
                else if (nameSim >= SimilarTitleThreshold)
                {
                    reasons.Add("Similar title");
                }
                if (descSim >= 0.45)
                {
                    reasons.Add("Matching plaque text");
                }

                // Put lower ID first for deterministic canonical ordering
                var (first, second) = a.Id < b.Id ? (a, b) : (b, a);

                pairs.Add((isDismissed, rank, dist, new DuplicatePairDto
                {
                    First = first,
                    Second = second,
                    DistanceMeters = dist,
                    NameSimilarity = nameSim,
                    DescriptionSimilarity = descSim,
                    Confidence = confidence,
                    Reason = string.Join(" • ", reasons),
                    IsDismissed = isDismissed,
                }));
            }
        }

        var active = pairs
            .Where(p => !p.Dismissed)
            .OrderBy(p => p.Rank)
            .ThenBy(p => p.Dist)
            .Take(maxResults)
            .Select(p => p.Dto);

        if (!includeDismissed)
        {
            return active.ToList();
        }

        var dismissed = pairs
            .Where(p => p.Dismissed)
            .OrderBy(p => p.Rank)
            .ThenBy(p => p.Dist)
            .Take(maxResults)
            .Select(p => p.Dto);

        return active.Concat(dismissed).ToList();
    }
}
