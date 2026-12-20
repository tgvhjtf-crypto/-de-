# APK release downloads · 安装包下载记录

On 20 December 2026 GitHub reported **530 downloads of 14 APK assets** on public releases marked as stable. Each release below contains one APK. We excluded previews, source archives, CI artifacts and third-party hosting. Repeat downloads and automated checks can increase the count. It cannot tell us how many people installed or actively use the app.

这是 GitHub 正式版 APK 的下载次数快照，可能包含重复下载和自动校验。未计入测试版、源码、构建产物或网盘。无法据此推算独立用户数。

| Release | APK downloads |
| --- | ---: |
| [v3.3.1](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.3.1) | 9 |
| [v3.1.61655305](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.1.61655305) | 30 |
| [v3.2.12](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.12) | 53 |
| [v3.2.11](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.11) | 2 |
| [v3.2.10](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.10) | 49 |
| [v3.2.9](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.9) | 77 |
| [v3.2.8](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.8) | 95 |
| [v3.2.7](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.7) | 10 |
| [v3.2.6](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.6) | 8 |
| [v3.2.5](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.5) | 10 |
| [v3.2.4](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.4) | 86 |
| [v3.2.3](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.3) | 96 |
| [v3.2.2](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.2) | 1 |
| [v3.2.1](https://github.com/tgvhjtf-crypto/-de-/releases/tag/v3.2.1) | 4 |

## Verify the counts

Open a release above or use the [GitHub Releases API](https://docs.github.com/en/rest/releases/releases#list-releases). Run this with GitHub CLI to see the current per-asset counts. Totals may change after the snapshot.

```bash
gh api --paginate 'repos/tgvhjtf-crypto/-de-/releases?per_page=100' --jq '
  .[] | select(.draft == false and .prerelease == false)
  | .tag_name as $tag | .assets[] | select(.name | endswith(".apk"))
  | [$tag, .name, .download_count] | @tsv'
```

[Back to StretchBox](../README.md)
