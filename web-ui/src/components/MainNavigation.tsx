import { ButtonBase } from '@mui/material';
import { Icon } from './Icon';

export type MainRoute = 'home' | 'recent' | 'favorites' | 'my';
const items = [
  { route: 'home', label: '首页', icon: 'home' },
  { route: 'recent', label: '最近', icon: 'history' },
  { route: 'favorites', label: '收藏', icon: 'favorite' },
  { route: 'my', label: '我的', icon: 'person' },
] as const;

export function MainNavigation({ wide, selected, onNavigate }: {
  wide: boolean; selected: MainRoute; onNavigate: (route: MainRoute) => void;
}) {
  return <nav className={wide ? 'navigation-rail' : 'bottom-nav'} aria-label="主导航">
    {items.map(item => <ButtonBase key={item.route}
      className={`${wide ? 'rail-item' : 'nav-item'}${selected === item.route ? ' active' : ''}`}
      aria-current={selected === item.route ? 'page' : undefined}
      onClick={() => onNavigate(item.route)}>
      <Icon name={item.icon} filled={selected === item.route} size={24} /><span>{item.label}</span>
    </ButtonBase>)}
  </nav>;
}
