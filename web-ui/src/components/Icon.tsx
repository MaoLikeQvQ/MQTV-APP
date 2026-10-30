import { SvgIcon } from '@mui/material';
import { legacyIcons } from '../theme/legacyIcons';

const paths = {
  netdisk: 'M19.35 10.04C18.67 6.59 15.64 4 12 4c-2.89 0-5.4 1.64-6.65 4.04C2.34 8.36 0 10.9 0 14c0 3.31 2.69 6 6 6h13a5 5 0 0 0 .35-9.96ZM19 18H6a4 4 0 0 1 0-8h.71A5.5 5.5 0 0 1 17.5 11.5v.5H19a3 3 0 0 1 0 6Z',
  search: 'M10 3a7 7 0 1 0 4.9 12l5.2 5.2 1.4-1.4-5.2-5.2A7 7 0 0 0 10 3Zm0 2a5 5 0 1 1 0 10 5 5 0 0 1 0-10Z',
  home: 'm12 3-9 8 1.3 1.5L5 12v9h6v-6h2v6h6v-9l.7.5L21 11Zm5 16h-2v-6H9v6H7v-8.8l5-4.5 5 4.5Z',
  back: 'm14.7 5.3-1.4-1.4L5.2 12l8.1 8.1 1.4-1.4L8 12Z',
  more: 'm8.6 4.6-1.4 1.5 5.9 5.9-5.9 5.9 1.4 1.5L16 12Z',
  close: 'm6.4 5-1.4 1.4 5.6 5.6L5 17.6 1.4 1.4 5.6-5.6 5.6 5.6 1.4-1.4-5.6-5.6L19 6.4 17.6 5 12 10.6Z',
  play: 'M8 4v16l13-8Z',
  history: 'M12 3a9 9 0 0 0-8 5V4H2v8h8v-2H5a7 7 0 1 1 0 5H3a9 9 0 1 0 9-12Zm-1 4v6l5 3 1-1.7-4-2.4V7Z',
  favorite: 'm12 3 2.8 5.7 6.2.9-4.5 4.4 1.1 6.2-5.6-3-5.6 3 1.1-6.2L3 9.6l6.2-.9Z',
  person: 'M12 3a4 4 0 1 0 0 8 4 4 0 0 0 0-8Zm0 2a2 2 0 1 1 0 4 2 2 0 0 1 0-4Zm0 8c-4.4 0-8 2.2-8 5v3h16v-3c0-2.8-3.6-5-8-5Zm0 2c3.4 0 6 1.6 6 3v1H6v-1c0-1.4 2.6-3 6-3Z',
  refresh: 'M17.7 6.3A8 8 0 1 0 20 14h-2a6 6 0 1 1-1.7-6.3L13 11h8V3Z',
  grid: 'M3 3h7v7H3Zm11 0h7v7h-7ZM3 14h7v7H3Zm11 0h7v7h-7Z',
};
export function Icon({ name, size = 22, filled = false }: { name: keyof typeof paths | keyof typeof legacyIcons; size?: number; filled?: boolean }) {
  const variant = filled && `${name}Filled` in legacyIcons ? `${name}Filled` : name;
  if (variant in legacyIcons) {
    const native = legacyIcons[variant as keyof typeof legacyIcons];
    return <SvgIcon sx={{ fontSize: size }} viewBox={native.viewBox}>{native.paths.map((path, index) => <path key={index} d={path.d} fillRule={path.fillRule} />)}</SvgIcon>;
  }
  return <SvgIcon sx={{ fontSize: size }}><path d={paths[name as keyof typeof paths]} /></SvgIcon>;
}
