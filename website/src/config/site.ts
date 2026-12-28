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
  version: 'v1.0.51',
  versionCode: 151,
  releaseDate: '2026-12-28',
  minRequirement: {
    zh: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
    en: 'PICO Space Pro (B3110) · PICO OS 6.3+ · Android API 35 (arm64-v8a)',
  },
  apkFileName: 'PureVideo-v1.0.51-arm64-v8a.apk',
  apkSize: '52.64 MiB',
  apkSha256: 'f09d60eca45ade00cdd6685d48b5138335911015b6b160b202f8e25f039d1cb0',
  releaseSummary: {
    zh: '彻底修复 B 站 20M+ 4K/8K 高码率视频频繁「正在缓冲」与快进卡顿：移除 2 MiB 串行切片改为纯连续流、引入跨云 UPOS 镜像智能交错兜底自动绕开 PCDN/302 劫持节点并在 6 秒内对 1.05× 慢节点无感热切，快进即时中止旧请求、满缓冲空闲原地续连不误拉黑，并升级全片源自适应缓冲池与 largeHeap 防高网速 OOM。',
    en: 'Eliminated frequent buffering and seek stalls on 20M+ Bilibili 4K/8K streams: replaced 2 MiB serial chunking with pure continuous streaming, added cross-vendor UPOS mirror round-robin fallback with PCDN/302-hijack avoidance and 6s seamless hot-switch on <1.05x slow nodes, instant seek abort, idle-socket in-place reconnect without blacklisting, and heap/bitrate-adaptive LoadControl with largeHeap across all sources.',
  },
  links: {
    downloadUrl: 'https://github.com/njzydark/PureVideo/releases/download/v1.0.51/PureVideo-v1.0.51-arm64-v8a.apk',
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
