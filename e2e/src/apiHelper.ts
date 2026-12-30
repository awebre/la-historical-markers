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

export async function getMarkerById(id: number): Promise<MarkerDto> {
  const res = await fetch(`${API_BASE}/api/markers/${id}`);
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
