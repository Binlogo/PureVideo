/**
 * PureVideo 官网统一配置文件
 * ---------------------------------------------------------------------------
 * 集中管理版本号、校验值、下载外链与实录视频路径。
 * 任意外链留空 "" 时自动降级为优雅的本地安装引导态，绝无死链。
 */

export interface SiteConfig {
  readonly appName: string;
  readonly packageName: string;
  readonly version: string;
  readonly versionCode: number;
  readonly releaseDate: string;
  readonly minRequirement: {
    readonly zh: string;
    readonly en: string;
  };
  readonly apkFileName: string;
  readonly apkSize: string;
  readonly apkSha256: string;
  readonly releaseSummary?: {
    readonly zh: string;
    readonly en: string;
  };
  readonly links: {
    readonly downloadUrl: string;
    readonly githubReleasesUrl: string;
    readonly githubRepoUrl: string;
    readonly communityUrl: string;
    readonly changelogUrl: string;
    readonly feedbackUrl: string;
  };
  readonly videos: {
    /** Hero 首屏宣传片（内嵌同步音轨，留空时显示静态首页巨幕；填入路径后滚入浮起自动播放） */
    readonly heroPromoMp4: string;
    readonly heroPromoPoster: string;
    readonly photonGlowMp4: string;
    readonly photonGlowPoster: string;
  };
}

export const SITE_CONFIG: SiteConfig = {
  appName: 'PureVideo',
  packageName: 'dev.njzy.purevideo',
  version: 'v1.0.52',
  versionCode: 152,
  releaseDate: '2026-12-29',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.52-arm64-v8a.apk',
  apkSize: '52.72 MiB',
  apkSha256: 'a1bd056da8a0bb1f8cfda61b29e1d88a89f9b3c2090a8641494f0d1f8dd0608a',
  releaseSummary: {
    zh: '播放器空间体验与连播全面升级：两翼凹面倾角与 680–920 dp 充裕高度、B 站单键常驻双翼与智能选集定位、片尾剩 5 秒提前倒计时无缝连播及 DV/HDR 激活提示防抖根修；B 站升级 48 dp 纯圆来源浮球、「热门/我的」左外侧悬浮侧栏、+Z 水晶球下拉刷新与 5 大 PGC 多维动态筛选；新增 Emby/Jellyfin 媒体库顺序与显隐管理并全端对齐 B3110 OS 6.4 眼动 Hover 圆角裁剪规范。',
    en: 'Upgraded spatial cinema wings (adaptive concave yaw & 680-920 dp height), persistent one-tap Bilibili dual wings with smart playlist scroll, 5s pre-end seamless auto-next, and debounced DV/HDR activation toast; refreshed Bilibili browsing with a 48 dp circular source orb, floating left spatial rails for Hot & Personal, +Z crystal-orb pull-to-refresh, and dynamic 5-category PGC filters; added per-source Emby/Jellyfin library ordering & visibility management plus B3110 OS 6.4 rounded eye-gaze hover clipping.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.52/PureVideo-v1.0.52-arm64-v8a.apk',
    githubReleasesUrl: 'https://github.com/njzydark/PureVideo/releases',
    githubRepoUrl: 'https://github.com/njzydark/PureVideo',
    communityUrl: '',
    changelogUrl: 'https://github.com/njzydark/PureVideo/blob/main/docs/CHANGELOG.md',
    feedbackUrl: 'https://github.com/njzydark/PureVideo/issues',
  },
  videos: {
    heroPromoMp4: './assets/videos/hero-promo.mp4',
    heroPromoPoster: './assets/screens/library-home.webp',
    photonGlowMp4: './assets/videos/photon-glow-demo.mp4',
    photonGlowPoster: './assets/videos/photon-glow-poster.webp',
  },
};

export function hasLink(url: string): boolean {
  return url.trim().length > 0;
}
