/** 选集正文只展示文件名，原始名称和播放身份仍由调用方保留。 */
export function episodeFileName(name: string): string {
  return name.split(/[\\/]/).at(-1)?.trim() || name;
}

/** 在倒序前绑定原序号；后台追加选集时已有编号保持不变。 */
export function numberedEpisodes<T>(episodes: T[]): { episode: T; number: number }[] {
  return episodes.map((episode, index) => ({ episode, number: index + 1 }));
}

/** 在按钮左上角显示序号，正文单行省略文件名。 */
export function EpisodeLabel({ name, number }: { name: string; number: number }) {
  return <><span className="episode-number" aria-hidden="true">{number}</span><span className="episode-name">{episodeFileName(name)}</span></>;
}
