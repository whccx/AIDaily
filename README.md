# AI 日报 1.1.0

原生 Android 阅读器，采用报刊版界面。应用 ID 为 `com.ruiye.aidaily`，可以和旧版 `com.aidaily` 同时安装。

## 构建和运行

Android Studio 打开项目根目录，选择 app 运行。使用 JDK 17、Android SDK 34、AGP 8.2.2 和 Gradle 8.5。项目内有 Gradle Wrapper 和带 MIT 许可的 jsoup 1.22.2。SDK 路径由 Android Studio 写入本机 local.properties。

```sh
./gradlew assembleDebug lintDebug
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 shell am start -n com.ruiye.aidaily/.MainActivity
```

## 入口

- 左上菜单可刷新、选择单一来源、查看两站共同报道、播放最新一期视频或核对各站同步时间。右上搜索在已加载的本机文章中查找，收藏页仅搜收藏。
- 点开文章可调字号、分享、收藏、打开原文。点图进入全屏，双击或双指缩放，拖动平移。
- 整期视频对应这条报道的中文刊期。内置播放器加载哔哩哔哩官方网页，需点击播放。页面另有哔哩哔哩与 YouTube 外部入口。单条报道中的视频链接由手机已安装的应用或浏览器打开。

## 数据与本机处理

- Sources.java 定义两个订阅地址，拆分中文 RSS 和英文日报页。点击只有标题的英文快讯时再访问详情。打开往期时按日期读取对应的英文历史页面。
- Digest.java 将各站最新一期交错排列，按英文专名、产品版本、部分中英文术语在最近三个日历日内匹配相关报道。若相差超过两天，首页只显示较新的一期。匹配采用规则，可能漏配或误配。匹配后保留两个链接和各自刊期，英文独有内容默认显示本机译文，可切回原文。
- Feed.java 将两站内容和解析结果分别写入应用私有目录。单站更新失败时保留可读缓存。封面山景是固定刊头装饰，文章配图来自报道。Photos.java 按需加载图片并限制本机图片缓存约 90 MiB。系统可能回收缓存。视频不做离线下载。
- 首次获取新闻、加载未缓存的媒体、查看外链需联网。无自建服务器、账号、在线翻译或模型接口。播放平台、外部网页、新闻图片的网络访问受各自站点约束。
- 正文与消息来自各站。新闻列表与详情选择器可能随站点改版而需要维护。


## 本地英译中

- 首次编译需要通过 Google Maven 拉取 ML Kit translate 17.0.3 等依赖。首次翻译需 Wi-Fi 下载语言包，真机安装后约 43 MiB。下载失败时保留英文，可点提示重试。
- LocalTranslation.java 在工作线程中调用本机翻译组件，按原文存到应用私有 SQLite 数据库 translations.db。重新启动后可直接命中相同原文。清除应用数据或卸载会移除翻译缓存。
- Terminology.java 保护部分公司、产品名称和金额等，翻译结果仍可能存在歧义。英文来源的标题、摘要和已抓取的段落可切换原文。合并报道优先展示原有中文，并在相关报道区域提供英译中。外部网页、图片文字、视频字幕不在翻译范围内。
- SDK 可联网下载语言包和发送使用统计，翻译不依赖云端模型。翻译标识采用 Google 官方素材包中的灰色短版。参见 [ML Kit 条款](https://developers.google.com/ml-kit/terms) 和 [标识规范](https://developers.google.com/ml-kit/language/translation/translation-terms)。
