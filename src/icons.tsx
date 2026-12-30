import Svg, { Circle, Path, Rect } from 'react-native-svg';

const SHAPES = {
  mic: (
    <>
      <Path d="M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3Z" />
      <Path d="M5.5 11a6.5 6.5 0 0 0 13 0" />
      <Path d="M12 17.5V21" />
    </>
  ),
  check: <Path d="m5 12.5 4.5 4.5L19 7.5" />,
  alert: <Path d="M12 6v8M12 18v.01" />,
  gear: (
    <>
      <Path d="M4 7h9M19 7h1M4 17h1M11 17h9" />
      <Circle cx="16" cy="7" r="2.6" />
      <Circle cx="8" cy="17" r="2.6" />
    </>
  ),
  back: <Path d="M15 5l-7 7 7 7" />,
  next: <Path d="M9 5l7 7-7 7" />,
  again: (
    <>
      <Path d="M4 12a8 8 0 0 1 13.7-5.6L20 8.500M20 4v4.500h-4.500" />
      <Path d="M20 12a8 8 0 0 1-13.7 5.6L4 15.500M4 20v-4.500h4.500" />
    </>
  ),
  plus: <Path d="M12 5v14M5 12h14" />,
  eye: (
    <>
      <Path d="M2.5 12S6 5.500 12 5.500 21.500 12 21.500 12 18 18.500 12 18.500 2.500 12 2.500 12Z" />
      <Circle cx="12" cy="12" r="3" />
    </>
  ),
  key: (
    <>
      <Circle cx="8" cy="15" r="4.5" />
      <Path d="M11.500 11.500 20 3M16.500 6.500l3 3" />
    </>
  ),
  apps: (
    <>
      <Rect x="4" y="4" width="6.5" height="6.5" rx="1.8" />
      <Rect x="13.5" y="4" width="6.5" height="6.5" rx="1.8" />
      <Rect x="4" y="13.5" width="6.5" height="6.5" rx="1.8" />
      <Rect x="13.5" y="13.5" width="6.5" height="6.5" rx="1.8" />
    </>
  ),
} as const;

export type IconName = keyof typeof SHAPES;

export function Icon({ name, size, color, weight = 2.2 }: { name: IconName; size: number; color: string; weight?: number }) {
  return (
    <Svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke={color}
      strokeWidth={weight}
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      {SHAPES[name]}
    </Svg>
  );
}

/** El borde del mar, con una ola detrás. Va justo encima de un bloque del color `sea`. */
export function Wave({ sea, wave }: { sea: string; wave: string }) {
  return (
    <Svg width="100%" height={WAVE} viewBox={`0 0 390 ${WAVE}`} preserveAspectRatio="none">
      <Path d={`M0 58C58 84 118 14 196 16s136 30 194 14V${WAVE}H0Z`} fill={wave} />
      <Path d={`M0 44C66 10 128 26 190 52s140 34 200-4V${WAVE}H0Z`} fill={sea} />
    </Svg>
  );
}

/** La orilla de arriba, cuando la pantalla entera es mar. */
export function Shore({ color }: { color: string }) {
  return (
    <Svg width="100%" height={118} viewBox="0 0 390 118" preserveAspectRatio="none">
      <Path d="M0 0H390V84C330 122 270 66 196 78S70 132 0 96Z" fill={color} />
    </Svg>
  );
}

export const WAVE = 80;
