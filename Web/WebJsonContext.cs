using System.Text.Json;
using System.Text.Json.Serialization;
using FastEndpoints;
using LAHistoricalMarkers.Web.Features.Auth;
using LaHistoricalMarkers.Core.Features.Markers;
using LaHistoricalMarkers.Core.Features.Moderation;
using LAHistoricalMarkers.Web.Endpoints;
using LAHistoricalMarkers.Web.Endpoints.MarkerPhotos;
using LAHistoricalMarkers.Web.Endpoints.Markers;

namespace LAHistoricalMarkers.Web;

// Generator CLI only discovers direct Endpoint<TRequest,TResponse> subclasses.
// Include DTOs behind our PublicApiEndpoint and OtpAuthenticedEndpoint bases.
[JsonSourceGenerationOptions(JsonSerializerDefaults.Web)]
[JsonSerializable(typeof(EmptyRequest))]
[JsonSerializable(typeof(EmptyResponse))]
[JsonSerializable(typeof(ErrorResponse))]
[JsonSerializable(typeof(Features.Moderation.DeleteMarkerError))]
[JsonSerializable(typeof(MarkerApprovalRequest))]
[JsonSerializable(typeof(EditMarkerRequest))]
[JsonSerializable(typeof(FeedbackRequest))]
[JsonSerializable(typeof(UserReportDto))]
[JsonSerializable(typeof(GetMarkerByIdRequest))]
[JsonSerializable(typeof(MarkersByRegionRequest))]
[JsonSerializable(typeof(MarkerTextSearchRequest))]
[JsonSerializable(typeof(SubmitMarkerRequest))]
[JsonSerializable(typeof(RejectMarkerRequest))]
[JsonSerializable(typeof(ResubmitMarkerRequest))]
[JsonSerializable(typeof(PriorRejectionMatchDto))]
[JsonSerializable(typeof(System.Collections.Generic.List<PriorRejectionMatchDto>))]
[JsonSerializable(typeof(PendingSubmissionDto))]
[JsonSerializable(typeof(IEnumerable<MarkerDto>))]
[JsonSerializable(typeof(DeleteMarkerPhotoEndpointRequest))]
[JsonSerializable(typeof(PostPhotoRequest))]
[JsonSerializable(typeof(PostPhotoResponse))]
[JsonSerializable(typeof(AddMarkerPhotosRequest))]
[JsonSerializable(typeof(AddMarkerPhotosResponse))]
[JsonSerializable(typeof(PendingPhotoDto))]
[JsonSerializable(typeof(List<PendingPhotoDto>))]
[JsonSerializable(typeof(AuthError))]
[JsonSerializable(typeof(AccountDeletionSummaryDto))]
[JsonSerializable(typeof(DeleteAccountRequest))]
[JsonSerializable(typeof(AccountDeletionResponseDto))]
[JsonSerializable(typeof(AccountDeletionConflict))]
[JsonSerializable(typeof(AppleAssociation))]
[JsonSerializable(typeof(AssetLink[]))]
#if DEBUG
[JsonSerializable(typeof(Features.Auth.DevLoginRequest))]
#endif
internal partial class WebJsonContext : JsonSerializerContext;

[JsonSourceGenerationOptions(JsonSerializerDefaults.Web, Converters = [typeof(JsonStringEnumConverter<MarkerType>)])]
[JsonSerializable(typeof(MarkerType[]))]
internal partial class FilterJsonContext : JsonSerializerContext;

internal sealed record AppleAssociation(AppleLinks Applinks, WebCredentials Webcredentials);
internal sealed record AppleLinks(AppleDetails[] Details);
internal sealed record AppleDetails(string[] AppIDs, Dictionary<string, string>[] Components);
internal sealed record WebCredentials(string[] Apps);
internal sealed record AssetLink(string[] Relation, AndroidTarget Target);
internal sealed record AndroidTarget(
    [property: JsonPropertyName("namespace")] string Namespace,
    [property: JsonPropertyName("package_name")] string PackageName,
    [property: JsonPropertyName("sha256_cert_fingerprints")] string[] Fingerprints);
