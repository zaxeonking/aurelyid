import {AbsoluteFill, Composition, registerRoot, spring, useCurrentFrame, useVideoConfig} from 'remotion';
import {BADGES, badgeSvg} from './badge';
import {plateSvg} from './platefx';
import {PlateDemo} from './plate';
import {AllCards, OneCard} from './card.jsx';

const TitleFx = () => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  return (
    <AbsoluteFill style={{background: '#08060f', display: 'grid', gridTemplateColumns: 'repeat(5, 220px)', gap: 24, placeContent: 'center'}}>
      {BADGES.map(([id, label, color], i) => (
        <div key={id} style={{textAlign: 'center', color, font: '600 20px sans-serif', transform: `scale(${spring({frame: frame - i * 3, fps, config: {damping: 11}})})`}}>
          <div style={{width: 200, margin: '0 auto'}} dangerouslySetInnerHTML={{__html: badgeSvg(i, frame / fps)}} />
          {label}
        </div>
      ))}
    </AbsoluteFill>
  );
};

const AllPlates = () => {
  const t = useCurrentFrame() / useVideoConfig().fps;
  return (
    <AbsoluteFill style={{background: '#08060f', display: 'grid', gridTemplateColumns: 'repeat(3, 360px)', placeContent: 'center'}}>
      {BADGES.map((b, i) => <div key={b[0]} dangerouslySetInnerHTML={{__html: plateSvg(i, t).replace('<svg ', '<svg width="360" ')}} />)}
    </AbsoluteFill>
  );
};

registerRoot(() => (
  <>
    <Composition id="AllPlates" component={AllPlates} width={1080} height={600} fps={30} durationInFrames={180} />
    <Composition id="TitleFx" component={TitleFx} width={1280} height={820} fps={30} durationInFrames={180} />
    <Composition id="Plate" component={PlateDemo} width={1080} height={600} fps={30} durationInFrames={180} />
    <Composition id="Card" component={OneCard} width={1080} height={800} fps={30} durationInFrames={1350} />
    <Composition id="AllCards" component={AllCards} width={1320} height={1600} fps={30} durationInFrames={180} />
  </>
));
