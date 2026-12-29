import { useColorScheme } from 'react-native';

// Los mismos colores están en Pieces.kt, para lo que va encima de otras apps.
const light = {
  background: '#F7F7F9',
  surface: '#FFFFFF',
  soft: '#F1F1F4',
  line: '#DEDEE3',
  text: '#141417',
  quiet: '#5D5D66',
  accent: '#2457E6',
  onAccent: '#FFFFFF',
  good: '#1A7F4E',
  bad: '#C62F27',
};

export type Theme = typeof light;

const dark: Theme = {
  background: '#111113',
  surface: '#1C1C1F',
  soft: '#2C2C31',
  line: '#3A3A40',
  text: '#F5F5F7',
  quiet: '#A9A9B2',
  accent: '#5B8CFF',
  onAccent: '#0B1020',
  good: '#4CC38A',
  bad: '#FF7A70',
};

export function useTheme(): Theme {
  return useColorScheme() === 'dark' ? dark : light;
}
