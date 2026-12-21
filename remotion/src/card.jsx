import {AbsoluteFill, useCurrentFrame, useVideoConfig} from 'remotion';
import {cardSvg} from './card.js';

const Svg = ({i, t, width}) => <div style={{width}} dangerouslySetInnerHTML={{__html: cardSvg(i, t).replace('<svg ', '<svg width="100%" ')}} />;

export const AllCards = () => {
  const t = useCurrentFrame() / useVideoConfig().fps;
  return (
    <AbsoluteFill style={{background: '#08060f', display: 'grid', gridTemplateColumns: 'repeat(3, 440px)', placeContent: 'center'}}>
      {Array.from({length: 15}, (_, i) => <Svg key={i} i={i} t={t} width={440} />)}
    </AbsoluteFill>
  );
};

// satu kartu bergantian, 3 detik per title
export const OneCard = () => {
  const {fps} = useVideoConfig();
  const frame = useCurrentFrame();
  return (
    <AbsoluteFill style={{background: '#08060f', justifyContent: 'center', alignItems: 'center'}}>
      <Svg i={Math.min(14, Math.floor(frame / (fps * 3)))} t={frame / fps} width={1060} />
    </AbsoluteFill>
  );
};
