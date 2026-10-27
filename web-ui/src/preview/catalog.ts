// Curated fixtures for visual review. No source APIs, scores or caches are simulated as live data.
export interface PreviewVideo {
  id: string;
  title: string;
  image: string;
  category: 'anime' | 'movie' | 'variety';
  subtitle: string;
  remark?: string;
}
export const catalog: PreviewVideo[] = [
  { id: 'natsume', title: '夏目友人帐', image: 'natsume', category: 'anime', subtitle: '温柔的相遇，漫长的夏天', remark: '全12集' },
  { id: 'interstellar', title: '星际穿越', image: 'interstellar', category: 'movie', subtitle: '穿越星河，寻找归途', remark: '高清' },
  { id: 'spirited-away', title: '千与千寻', image: 'spirited-away', category: 'anime', subtitle: '在另一个世界，找到自己', remark: '高清' },
  { id: 'your-name', title: '你的名字。', image: 'your-name', category: 'anime', subtitle: '跨越时间的约定', remark: '高清' },
  { id: 'inception', title: '盗梦空间', image: 'inception', category: 'movie', subtitle: '梦境深处，真相之外', remark: '高清' },
  { id: 'totoro', title: '龙猫', image: 'totoro', category: 'anime', subtitle: '风经过的地方', remark: '高清' },
  { id: 'wall-e', title: '机器人总动员', image: 'wall-e', category: 'movie', subtitle: '一场关于陪伴的太空旅行', remark: '高清' },
  { id: 'running-man', title: 'Running Man', image: 'running-man', category: 'variety', subtitle: '把日常变成一场快乐的游戏', remark: '更新至第8期' },
];
export const channels = [
  { key: 'recommend', label: '推荐' }, { key: 'anime', label: '动漫' },
  { key: 'movie', label: '电影' }, { key: 'variety', label: '综艺' },
] as const;
export type Channel = typeof channels[number]['key'];
export const sourceFixtures = [
  { key: 'ff', name: '非凡资源', latency: 326 },
  { key: 'lz', name: '量子资源', latency: 782 },
  { key: 'bd', name: '暴风资源', latency: 1260 },
  { key: 'wk', name: '无尽资源', latency: 1820 },
];
