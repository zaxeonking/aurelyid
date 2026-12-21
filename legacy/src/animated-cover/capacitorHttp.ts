import { CapacitorHttp } from '@capacitor/core';
import type { HttpGet } from './animatedCover';

/** GET lewat lapisan native Capacitor (tanpa CORS). Butuh `plugins.CapacitorHttp.enabled` tidak wajib. */
export const capacitorHttpGet: HttpGet = async (url, headers) => {
  const r = await CapacitorHttp.get({ url, headers, responseType: 'text', connectTimeout: 10000, readTimeout: 15000 });
  return { status: r.status, text: typeof r.data === 'string' ? r.data : JSON.stringify(r.data) };
};

export const capacitorHttpPostJson: import('./spotifyCanvasSource').HttpPostJson = async (url, body, headers) => {
  const r = await CapacitorHttp.post({ url, headers, data: body, responseType: 'text', connectTimeout: 10000, readTimeout: 15000 });
  return { status: r.status, text: typeof r.data === 'string' ? r.data : JSON.stringify(r.data) };
};
