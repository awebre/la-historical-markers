const API_BASE = process.env.API_URL ?? 'http://localhost:5295';

export interface MarkerDto {
  id: number;
  name: string;
  description: string;
  latitude: number;
  longitude: number;
  imageFileName: string | null;
  isApproved: boolean;
  createdTimestamp: string;
  distance: number;
  type: number;
  photos: Array<{ fileGuid: string; markerId: number; fileName: string }>;
}

export async function ensureApiHealthy(): Promise<void> {
  const res = await fetch(`${API_BASE}/api`);
  if (!res.ok) {
    throw new Error(`Local Aspire API at ${API_BASE} is not healthy (HTTP ${res.status}). Start AppHost first.`);
  }
}

/**
 * Resets the local/Testing SQL database back to the canonical 5 seeded markers + local-test-otp
 * in ~150ms via the DEBUG-only POST /api/dev/reset endpoint (no-ops cleanly if unavailable).
 */
export async function resetLocalDatabase(): Promise<boolean> {
  const res = await fetch(`${API_BASE}/api/dev/reset`, { method: 'POST' });
  if (res.status === 204 || res.ok) {
    return true;
  }
  if (res.status === 404) {
    return false;
  }
  throw new Error(`POST /api/dev/reset failed with HTTP ${res.status}`);
}

export interface DevLoginResult {
  accessToken: string;
  user: {
    id: string;
    userName: string;
    displayName: string;
    roles: string[];
  };
}

export async function devLogin(
  userName = 'local-admin',
  displayName = 'Local Dev Admin',
  role: 'Admin' | 'Moderator' = 'Admin',
): Promise<DevLoginResult> {
  const res = await fetch(`${API_BASE}/api/auth/dev-login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ userName, displayName, role }),
  });
  if (!res.ok) {
    throw new Error(`POST /api/auth/dev-login failed with HTTP ${res.status}`);
  }
  return (await res.json()) as DevLoginResult;
}

export async function submitMarkerViaApi(params: {
  name: string;
  description: string;
  latitude: number;
  longitude: number;
  type?: number;
  accessToken?: string;
}): Promise<{ id: number }> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (params.accessToken) {
    headers.Authorization = `Bearer ${params.accessToken}`;
  }
  const res = await fetch(`${API_BASE}/api/markers`, {
    method: 'POST',
    headers,
    body: JSON.stringify({
      name: params.name,
      description: params.description,
      latitude: params.latitude,
      longitude: params.longitude,
      type: params.type ?? 0,
      imageGuids: [],
      deepLinkBaseUrl: 'lahm:///admin/marker/',
    }),
  });
  if (!res.ok) {
    throw new Error(`POST /api/markers failed with HTTP ${res.status}`);
  }
  return (await res.json()) as { id: number };
}

export async function mergeMarkersViaApi(
  targetMarkerId: number,
  sourceMarkerId: number,
  fields: {
    name: string;
    description: string;
    latitude: number;
    longitude: number;
    type?: number;
    isApproved?: boolean;
  },
  accessToken: string,
): Promise<void> {
  const res = await fetch(`${API_BASE}/api/moderation/markers/${targetMarkerId}/merge`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: `Bearer ${accessToken}`,
    },
    body: JSON.stringify({
      sourceMarkerId,
      name: fields.name,
      description: fields.description,
      latitude: fields.latitude,
      longitude: fields.longitude,
      type: fields.type ?? 0,
      isApproved: fields.isApproved ?? true,
      keepPhotoGuids: [],
    }),
  });
  if (!res.ok) {
    throw new Error(`POST /api/moderation/markers/${targetMarkerId}/merge failed with HTTP ${res.status}`);
  }
}

export async function deleteMarkerViaApi(
  markerId: number,
  reason: string | undefined,
  accessToken: string,
): Promise<void> {
  const qs = reason ? `?reason=${encodeURIComponent(reason)}` : '';
  const res = await fetch(`${API_BASE}/api/moderation/markers/${markerId}${qs}`, {
    method: 'DELETE',
    headers: { Authorization: `Bearer ${accessToken}` },
  });
  if (!res.ok) {
    throw new Error(`DELETE /api/moderation/markers/${markerId} failed with HTTP ${res.status}`);
  }
}

export async function approveMarkerViaApi(
  markerId: number,
  accessToken: string,
): Promise<void> {
  const res = await fetch(`${API_BASE}/api/markers/${markerId}/approval/true`, {
    method: 'GET',
    headers: {
      Authorization: `Bearer ${accessToken}`,
    },
  });
  if (!res.ok) {
    throw new Error(`GET /api/markers/${markerId}/approval/true failed with HTTP ${res.status}`);
  }
}

const TINY_PNG_BASE64 =
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==';

export async function reportMarkerViaApi(markerId: number, report: string): Promise<void> {
  const res = await fetch(`${API_BASE}/api/markers/report`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ markerId, report }),
  });
  if (!res.ok) {
    throw new Error(`POST /api/markers/report failed with HTTP ${res.status}`);
  }
}

export async function uploadTinyPhotoViaApi(): Promise<string> {
  const bytes = Buffer.from(TINY_PNG_BASE64, 'base64');
  const form = new FormData();
  form.append('file', new Blob([bytes], { type: 'image/png' }), 'e2e.png');
  const res = await fetch(`${API_BASE}/api/marker-photos`, {
    method: 'POST',
    body: form,
  });
  if (!res.ok) {
    throw new Error(`POST /api/marker-photos failed with HTTP ${res.status}`);
  }
  const body = (await res.json()) as { photoGuid: string };
  return body.photoGuid;
}

export async function addPhotosToMarkerViaApi(
  markerId: number,
  photoGuids: string[],
  accessToken?: string,
): Promise<{ approvedImmediately: boolean; addedCount: number }> {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (accessToken) {
    headers.Authorization = `Bearer ${accessToken}`;
  }
  const res = await fetch(`${API_BASE}/api/markers/${markerId}/photos`, {
    method: 'POST',
    headers,
    body: JSON.stringify({ photoGuids }),
  });
  if (!res.ok) {
    throw new Error(`POST /api/markers/${markerId}/photos failed with HTTP ${res.status}`);
  }
  return (await res.json()) as { approvedImmediately: boolean; addedCount: number };
}

export async function getMarkerStatus(id: number): Promise<number> {
  const res = await fetch(`${API_BASE}/api/markers/${id}`);
  return res.status;
}

export async function getMarkerById(id: number, otp?: string): Promise<MarkerDto> {
  const qs = otp ? `?otp=${encodeURIComponent(otp)}` : '';
  const res = await fetch(`${API_BASE}/api/markers/${id}${qs}`);
  if (!res.ok) {
    throw new Error(`GET /api/markers/${id} failed with HTTP ${res.status}`);
  }
  return (await res.json()) as MarkerDto;
}

export async function searchMarkers(
  query: string,
  userLocation = { latitude: 30.4474, longitude: -91.189 },
): Promise<MarkerDto[]> {
  const loc = encodeURIComponent(JSON.stringify(userLocation));
  const res = await fetch(
    `${API_BASE}/api/markers/search/${encodeURIComponent(query)}?userLocation=${loc}`,
  );
  if (!res.ok) {
    throw new Error(`GET /api/markers/search/${query} failed with HTTP ${res.status}`);
  }
  return (await res.json()) as MarkerDto[];
}
