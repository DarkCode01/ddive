import { useColorScheme } from 'react-native';

import { useStored } from './storage';

// Los colores de Marea. Los mismos están en Pieces.kt, para lo que va encima de otras apps.
const light = {
  background: '#FFFFFF',
  soft: '#E6F2F1',
  line: '#D5E3E3',
  ink: '#06343A',
  quiet: '#48666A',
  sea: '#0A6B76',
  /** La ola de atrás. */
  wave: '#7CC7C9',
  onSea: '#FFFFFF',
  foam: '#DDF3F0',
  /** Lo que se escribe sobre la espuma. Es igual de noche. */
  onFoam: '#06343A',
  stop: '#C93A1D',
  onStop: '#FFFFFF',
  tint: '#FBE3DC',
  /** Un error, o algo que salió mal. */
  onTint: '#A82C12',
};

export type Theme = typeof light;

const dark: Theme = {
  background: '#04252A',
  soft: '#0A343A',
  line: '#17474E',
  ink: '#EAFBF9',
  quiet: '#9FC3C4',
  sea: '#0C7480',
  wave: '#0B4B54',
  onSea: '#FFFFFF',
  foam: '#D3F2EE',
  onFoam: '#06343A',
  stop: '#FF9076',
  onStop: '#3A0D02',
  tint: '#4A241B',
  onTint: '#FFB3A0',
};

export type ThemeChoice = 'auto' | 'light' | 'dark';

/** Claro, oscuro, o lo que diga el teléfono. Kotlin lee el mismo ajuste. */
export function useThemeChoice() {
  return useStored<ThemeChoice>('theme', 'auto');
}

export function useIsDark(): boolean {
  const [choice] = useThemeChoice();
  const phoneIsDark = useColorScheme() === 'dark';
  return choice === 'auto' ? phoneIsDark : choice === 'dark';
}

export function useTheme(): Theme {
  return useIsDark() ? dark : light;
}
