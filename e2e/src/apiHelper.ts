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
