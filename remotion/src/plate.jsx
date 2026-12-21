import {useCurrentFrame, useVideoConfig} from 'remotion';
import {BADGES, badgeSvg} from './badge';

// Plat nama + progres, padanan TitlePlate.kt
export const PlateDemo = ({index = 6, progress = 0.06}) => {
  const t = useCurrentFrame() / useVideoConfig().fps;
  const [, label, , color] = BADGES[index];
  const next = BADGES[index + 1]?.[2] ?? color;
  const clip = 'polygon(8% 0, 90% 0, 100% 50%, 90% 100%, 8% 100%, 0 50%)';
  const sweep = ((t * 45) % 160) - 30;
  return (
    <div style={{position: 'absolute', inset: 0, background: '#08060f', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 60, font: '700 46px sans-serif', color: '#fff'}}>
      <div style={{filter: `drop-shadow(0 0 ${14 + Math.sin(t * 2.4) * 8}px ${color})`}}>
        <div style={{clipPath: clip, background: color, padding: 4}}>
          <div style={{clipPath: clip, display: 'flex', alignItems: 'center', gap: 20, padding: '10px 80px 10px 14px', background: `linear-gradient(115deg, transparent ${sweep - 12}%, #ffffff55 ${sweep}%, transparent ${sweep + 12}%), linear-gradient(90deg, #0c0a18, ${color}99)`}}>
            <div style={{width: 110, height: 110}} dangerouslySetInnerHTML={{__html: badgeSvg(index, t).replace('width="200" height="200"', 'width="110" height="110"')}} />
            {label}
          </div>
        </div>
      </div>
      <div style={{width: 800, height: 30, borderRadius: 15, background: '#ffffff14'}}>
        <div style={{width: `${Math.max(4, progress * 100 * Math.min(1, t / 1.5))}%`, height: '100%', borderRadius: 15, background: `linear-gradient(90deg, ${color}, ${next})`, boxShadow: `0 0 ${18 + Math.sin(t * 4) * 8}px ${next}`}} />
      </div>
    </div>
  );
};
