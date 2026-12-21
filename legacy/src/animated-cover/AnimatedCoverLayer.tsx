import { useEffect, useRef, useState } from 'react';
import Hls from 'hls.js'; // npm i hls.js
import type { AnimatedCoverRepository } from './animatedCover';

/**
 * Taruh DI ATAS <CoverArt/> di pemutar penuh (satu saja; bukan di mini/kartu). Transparan sampai bingkai pertama
 * tampil, jadi sampul diam tetap terlihat saat mencari atau bila lagu tidak punya sampul bergerak.
 */
export function AnimatedCoverLayer(props: {
  repo: AnimatedCoverRepository | null;
  enabled: boolean; // saklar pengguna, MATI secara bawaan
  title: string;
  artist: string;
  album: string;
  className?: string;
}) {
  const { repo, enabled, title, artist, album } = props;
  const [url, setUrl] = useState<string | null>(null);
  const [shown, setShown] = useState(false);
  const video = useRef<HTMLVideoElement>(null);
  const reduce = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  const active = enabled && !reduce && !!repo && !!title;

  useEffect(() => {
    setUrl(null);
    setShown(false);
    if (!active || !repo) return;
    let cancelled = false;
    repo.find(title, artist, album).then((c) => !cancelled && setUrl(c?.videoUrl ?? null)).catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [active, repo, title, artist, album]);

  useEffect(() => {
    const el = video.current;
    if (!el || !url) return;
    let hls: Hls | null = null;
    if (el.canPlayType('application/vnd.apple.mpegurl')) el.src = url;
    else if (Hls.isSupported()) {
      hls = new Hls({ enableWorker: true });
      hls.loadSource(url);
      hls.attachMedia(el);
    } else return;
    el.play().catch(() => {});
    // Jeda saat aplikasi ke latar (hemat baterai dan data).
    const onVis = () => (document.hidden ? el.pause() : void el.play().catch(() => {}));
    document.addEventListener('visibilitychange', onVis);
    return () => {
      document.removeEventListener('visibilitychange', onVis);
      hls?.destroy();
      el.removeAttribute('src');
      el.load();
    };
  }, [url]);

  if (!active || !url) return null;
  return (
    <video
      ref={video}
      muted
      loop
      playsInline
      onPlaying={() => setShown(true)}
      className={props.className}
      style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'cover', opacity: shown ? 1 : 0, transition: 'opacity 400ms' }}
    />
  );
}
