import { type ReactNode, useEffect, useRef, useState } from 'react';
import {
  Animated,
  Easing,
  Pressable,
  ScrollView,
  type StyleProp,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  type TextInputProps,
  type TextStyle,
  View,
  type ViewStyle,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { Icon, type IconName, Wave } from './icons';
import { useTheme } from './theme';

// Los archivos están en modules/phone-agent/android/src/main/assets/fonts, y Kotlin usa los mismos.
const FONTS = { regular: 'Gabarito-Regular', medium: 'Gabarito-Medium', bold: 'Gabarito-Bold' } as const;

type TxtProps = {
  children: ReactNode;
  size?: number;
  weight?: keyof typeof FONTS;
  color?: string;
  style?: StyleProp<TextStyle>;
  selectable?: boolean;
  lines?: number;
  heading?: boolean;
};

export function Txt({ children, size = 18, weight = 'regular', color, style, selectable, lines, heading }: TxtProps) {
  const theme = useTheme();
  const type: TextStyle = {
    fontFamily: FONTS[weight],
    fontSize: size,
    lineHeight: Math.round(size * (size >= 28 ? 1.08 : 1.35)),
    color: color ?? theme.ink,
    includeFontPadding: false,
  };
  return (
    <Text accessibilityRole={heading ? 'header' : undefined} numberOfLines={lines} selectable={selectable} style={[type, style]}>
      {children}
    </Text>
  );
}

/** Una explicación, más tenue que el texto. */
export function Note({ children, style }: { children: ReactNode; style?: StyleProp<TextStyle> }) {
  return (
    <Txt size={16} color={useTheme().quiet} style={style}>
      {children}
    </Txt>
  );
}

export function ErrorText({ children }: { children: string | null }) {
  const theme = useTheme();
  if (children === null) return null;
  return (
    <Txt size={17} color={theme.onTint}>
      {children}
    </Txt>
  );
}

export function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : String(error);
}

type ButtonProps = {
  title: string;
  onPress: () => void;
  /** `foam` y `ghost` son para encima del mar; los demás, para el fondo claro. */
  kind?: 'primary' | 'plain' | 'danger' | 'foam' | 'ghost' | 'bare';
  disabled?: boolean;
  /** Estira el botón para llenar la fila. */
  wide?: boolean;
  height?: number;
  size?: number;
  /** Pone el cuadrito de parar. */
  stop?: boolean;
};

export function Button(props: ButtonProps) {
  const { title, onPress, kind = 'plain', disabled = false, wide = false, height = 56, size = 18, stop = false } = props;
  const theme = useTheme();
  const [background, color, border] = {
    primary: [theme.sea, theme.onSea, theme.sea],
    plain: ['transparent', theme.ink, theme.ink],
    danger: [theme.stop, theme.onStop, theme.stop],
    foam: [theme.foam, theme.onFoam, theme.foam],
    ghost: ['transparent', theme.onSea, theme.foam],
    bare: ['transparent', theme.onSea, 'transparent'],
  }[kind];
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled }}
      disabled={disabled}
      onPress={onPress}
      style={({ pressed }) => [
        styles.button,
        { minHeight: height, borderRadius: height / 2, backgroundColor: background, borderColor: border },
        wide && styles.fill,
        { opacity: disabled ? 0.45 : pressed ? 0.75 : 1 },
      ]}
    >
      {stop && <View style={[styles.stop, { backgroundColor: color }]} />}
      <Txt size={size} weight={kind === 'ghost' ? 'regular' : 'bold'} color={color} style={styles.centerText}>
        {title}
      </Txt>
    </Pressable>
  );
}

type RoundButtonProps = {
  icon: IconName;
  label: string;
  onPress: () => void;
  size: number;
  iconSize: number;
  background?: string;
  color: string;
  border?: string;
  disabled?: boolean;
  /** Late mientras escucha. */
  beating?: boolean;
};

export function RoundButton(props: RoundButtonProps) {
  const { icon, label, onPress, size, iconSize, background = 'transparent', color, border, disabled = false, beating = false } = props;
  const scale = useBeat(beating, 0.92);
  return (
    <Animated.View style={{ transform: [{ scale }] }}>
      <Pressable
        accessibilityLabel={label}
        accessibilityRole="button"
        disabled={disabled}
        onPress={onPress}
        style={({ pressed }) => [
          styles.center,
          { width: size, height: size, borderRadius: size / 2, backgroundColor: background, opacity: pressed ? 0.75 : 1 },
          border !== undefined && { borderWidth: 2, borderColor: border },
        ]}
      >
        <Icon name={icon} size={iconSize} color={color} weight={iconSize > 40 ? 1.9 : 2.2} />
      </Pressable>
    </Animated.View>
  );
}

/** Va y vuelve entre 1 y `low` mientras `on` sea true. */
function useBeat(on: boolean, low: number): Animated.Value {
  const value = useRef(new Animated.Value(1)).current;
  useEffect(() => {
    if (!on) {
      value.setValue(1);
      return;
    }
    const to = (toValue: number) =>
      Animated.timing(value, { toValue, duration: 750, easing: Easing.inOut(Easing.quad), useNativeDriver: true });
    const loop = Animated.loop(Animated.sequence([to(low), to(1)]));
    loop.start();
    return () => loop.stop();
  }, [on, low, value]);
  return value;
}

/** La marca de Ddive, un aro con un punto. Late mientras trabaja, igual que en la barra de encima. */
export function Mark({ size = 24, color, working = false }: { size?: number; color: string; working?: boolean }) {
  const opacity = useBeat(working, 0.4);
  const ring: ViewStyle = { width: size, height: size, borderRadius: size / 2, borderWidth: size * 0.1, borderColor: color };
  const dot: ViewStyle = { width: size * 0.32, height: size * 0.32, borderRadius: size, backgroundColor: color };
  return (
    <Animated.View style={[styles.center, ring, { opacity }]}>
      <View style={dot} />
    </Animated.View>
  );
}

/** El mar del fondo de la pantalla, donde van los controles, a mano del pulgar. */
export function Sea({ children, style }: { children: ReactNode; style?: StyleProp<ViewStyle> }) {
  const theme = useTheme();
  const insets = useSafeAreaInsets();
  return (
    <View>
      <Wave sea={theme.sea} wave={theme.wave} />
      <View style={[styles.sea, { backgroundColor: theme.sea, paddingBottom: insets.bottom + 20 }, style]}>{children}</View>
    </View>
  );
}

/** Una pantalla de Ajustes: título con la flecha para volver, y el contenido debajo. */
export function Page({ title, onBack, children }: { title: string; onBack: () => void; children: ReactNode }) {
  const theme = useTheme();
  const insets = useSafeAreaInsets();
  return (
    <View style={[styles.fill, { paddingTop: insets.top + 8 }]}>
      <View style={styles.header}>
        <RoundButton icon="back" label="Volver" onPress={onBack} size={48} iconSize={26} color={theme.ink} />
        <Txt heading size={34} weight="bold" style={styles.fill}>
          {title}
        </Txt>
      </View>
      <ScrollView
        contentContainerStyle={[styles.page, { paddingBottom: insets.bottom + 32 }]}
        keyboardShouldPersistTaps="handled"
        style={styles.fill}
      >
        {children}
      </ScrollView>
    </View>
  );
}

/** Un grupo con título. Lo separa el espacio, no una caja. */
export function Section({ title, children }: { title?: string; children: ReactNode }) {
  return (
    <View style={styles.section}>
      {title !== undefined && (
        <Txt size={20} weight="bold">
          {title}
        </Txt>
      )}
      {children}
    </View>
  );
}

/** Una fila de Ajustes: qué es, cómo está, y la flecha para cambiarlo. */
export function LinkRow({ label, value, onPress }: { label: string; value?: string; onPress: () => void }) {
  const theme = useTheme();
  return (
    <Pressable
      accessibilityRole="button"
      onPress={onPress}
      style={({ pressed }) => [styles.link, { borderColor: theme.line, opacity: pressed ? 0.6 : 1 }]}
    >
      <Txt weight="medium">{label}</Txt>
      <Txt size={17} color={theme.quiet} lines={1} style={styles.value}>
        {value ?? ''}
      </Txt>
      <Icon name="next" size={18} color={theme.quiet} />
    </Pressable>
  );
}

type SwitchRowProps = {
  label: string;
  note?: string;
  value: boolean;
  onChange: (value: boolean) => void;
  disabled?: boolean;
};

export function SwitchRow({ label, note, value, onChange, disabled = false }: SwitchRowProps) {
  const theme = useTheme();
  return (
    <View style={styles.row}>
      <View style={styles.fill}>
        <Txt weight="medium" color={disabled ? theme.quiet : theme.ink}>
          {label}
        </Txt>
        {note !== undefined && <Note>{note}</Note>}
      </View>
      <Switch
        accessibilityLabel={label}
        disabled={disabled}
        onValueChange={onChange}
        thumbColor={value ? theme.onSea : theme.quiet}
        trackColor={{ true: theme.sea, false: theme.line }}
        value={value}
      />
    </View>
  );
}

/** Un campo para escribir. Con `foam` va encima del mar. */
export function Field({ style, foam = false, ...props }: TextInputProps & { foam?: boolean }) {
  const theme = useTheme();
  const colors: TextStyle = foam
    ? { backgroundColor: theme.foam, color: theme.onFoam, fontSize: 20, borderRadius: 24, minHeight: 64 }
    : { backgroundColor: theme.soft, color: theme.ink, fontSize: 18, borderRadius: 20, minHeight: 56 };
  return (
    <TextInput
      cursorColor={foam ? theme.onFoam : theme.sea}
      placeholderTextColor={foam ? '#3F6468' : theme.quiet}
      style={[styles.field, colors, style]}
      {...props}
    />
  );
}

/** Para elegir una entre pocas opciones. La marca se desliza de una a otra. */
export function Segments<Key extends string>(props: {
  options: readonly { key: Key; title: string }[];
  selected: Key;
  onSelect: (key: Key) => void;
}) {
  const { options, selected, onSelect } = props;
  const theme = useTheme();
  const [width, setWidth] = useState(0);
  const index = options.findIndex(({ key }) => key === selected);
  const position = useRef(new Animated.Value(index)).current;

  useEffect(() => {
    Animated.spring(position, { toValue: index, useNativeDriver: true, bounciness: 3, speed: 16 }).start();
  }, [index, position]);

  const step = (width - 2 * SEGMENT_PADDING) / options.length;
  return (
    <View
      accessibilityRole="radiogroup"
      onLayout={(event) => setWidth(event.nativeEvent.layout.width)}
      style={[styles.segments, { backgroundColor: theme.soft }]}
    >
      {width > 0 && (
        <Animated.View
          style={[
            styles.thumb,
            { width: step, backgroundColor: theme.sea, transform: [{ translateX: Animated.multiply(position, step) }] },
          ]}
        />
      )}
      {options.map(({ key, title }) => (
        <Pressable
          key={key}
          accessibilityRole="radio"
          accessibilityState={{ checked: key === selected }}
          onPress={() => onSelect(key)}
          style={styles.segment}
        >
          <Txt size={17} weight="bold" color={key === selected ? theme.onSea : theme.ink}>
            {title}
          </Txt>
        </Pressable>
      ))}
    </View>
  );
}

/** Hace aparecer su contenido con un movimiento corto. */
export function Appear({ children, style }: { children: ReactNode; style?: StyleProp<ViewStyle> }) {
  const progress = useRef(new Animated.Value(0)).current;
  useEffect(() => {
    Animated.timing(progress, {
      toValue: 1,
      duration: 240,
      easing: Easing.out(Easing.cubic),
      useNativeDriver: true,
    }).start();
  }, [progress]);
  const translateY = progress.interpolate({ inputRange: [0, 1], outputRange: [12, 0] });
  return <Animated.View style={[style, { opacity: progress, transform: [{ translateY }] }]}>{children}</Animated.View>;
}

const SEGMENT_PADDING = 5;

export const styles = StyleSheet.create({
  fill: { flex: 1 },
  center: { alignItems: 'center', justifyContent: 'center' },
  centerText: { textAlign: 'center' },
  row: { flexDirection: 'row', alignItems: 'center', gap: 12, minHeight: 56 },
  mono: { fontSize: 14, lineHeight: 20 },
  button: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 9, paddingHorizontal: 20, borderWidth: 2 },
  stop: { width: 12, height: 12, borderRadius: 2 },
  // Un punto más arriba, para que no se vea una línea entre la ola y el mar.
  sea: { marginTop: -1, paddingHorizontal: 28, paddingTop: 12 },
  header: { flexDirection: 'row', alignItems: 'center', gap: 6, paddingHorizontal: 14, paddingBottom: 8 },
  page: { paddingHorizontal: 24, paddingTop: 8, gap: 28 },
  section: { gap: 14 },
  link: { flexDirection: 'row', alignItems: 'center', gap: 6, minHeight: 56, borderBottomWidth: 1 },
  value: { flex: 1, textAlign: 'right', paddingLeft: 12 },
  field: { fontFamily: FONTS.medium, paddingHorizontal: 20, paddingVertical: 12, includeFontPadding: false },
  segments: { flexDirection: 'row', borderRadius: 30, padding: SEGMENT_PADDING },
  segment: { flex: 1, minHeight: 50, alignItems: 'center', justifyContent: 'center' },
  thumb: { position: 'absolute', top: SEGMENT_PADDING, bottom: SEGMENT_PADDING, left: SEGMENT_PADDING, borderRadius: 25 },
});
