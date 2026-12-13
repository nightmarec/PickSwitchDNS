# PickSwitchDNS

PickSwitchDNS 是一款 Android 上的 Nintendo Switch 下载加速 DNS 优选工具。手机连上与 Switch 相同的 Wi-Fi，点「开始测速」，即可比较各个 DNS 解析出的任天堂 CDN 节点的实际下载速度。应用只提供建议，需在主机上手动配置。

**更换 DNS 可能改善游戏下载、更新和 eShop 访问速度，不会降低 P2P 联机延迟。** 结果取决于当前网络、时段和 CDN 调度。切换网络后建议重新测速。

## 测速原理与结果解读

1. 应用通过各主 DNS **并发解析** `ctest-dl-lp1.cdn.nintendo.net` 的 IPv4 地址，最多同时执行 6 个查询。解析成功后，再用同一 DNS 查询游戏下载域名 `atum.hac.lp1.d4c.nintendo.net`。
2. 应用按测速域名返回的首个 **IP 去重**，逐个节点下载任天堂的 `/30m` 文件。同 IP 只测一次，各 DNS 保留自己的解析延迟和游戏域名结果。每个节点从收到首字节起采样最多 4 秒，最多读取 30 MiB，建议使用 Wi-Fi。

成功项按下载速度从高到低排列，速度相同时优先选择解析延迟更低的 DNS。备用 DNS 仅供配置参考。另有几项信息可以帮助判断结果是否适用。

- **游戏服同节点**表示测速 IP 与 `atum` IP 位于同一 IPv4 `/24` 网段，不能据此确定物理服务器相同。不同网段时会列出游戏服 IP。未取得游戏服 IP 时不显示标记，也不影响测速排名。
- **网络诊断**会提示疑似 Fake-IP、DNS 劫持或全部解析失败。多个 DNS 指向同一 IP 也可能来自正常的 CDN 调度。出现异常时，先检查代理、VPN 和路由器的 DNS 设置。
- **地区筛选**在结果包含至少两个地区时可用。切换地区保留全局名次和全局推荐。应用在本机保存最近一次完整结果和时间，中途停止会保留旧记录。「清空记录」不会删除 DNS 源。

## 在 Nintendo Switch 上配置

1. 在 HOME 菜单打开「设置」→「互联网」→「互联网设置」。
2. 选择当前 Wi-Fi，进入「更改设置」，将「DNS 设置」设为「手动」。
3. 对照推荐卡填写主 DNS 和备用 DNS。请使用 DNS 地址，避免误填测速 CDN 或游戏服 IP。
4. 保存后选择「测试连接」，再用实际游戏下载或更新验证效果。如需恢复，改回「自动」并保存。

## DNS 源管理

点击首页右上角的「DNS 源管理」。在「自定义 DNS」中可以添加或删除自己的条目。在「远程订阅」中填写可信的 HTTP 或 HTTPS JSON 地址，点「更新订阅」。建议使用 HTTPS。

更新成功后，本机保存订阅地址和有效条目。下次启动直接读取缓存，更新失败会保留上次订阅。「清除订阅」仅移除远程地址和缓存。按 ID 或主 DNS 地址去重时，内置优先，其次是自定义，最后是订阅。远程数量只统计当前可用的条目，删除冲突的自定义项后会恢复对应的订阅项。

### 订阅 JSON 格式

根对象必须包含 `servers` 数组。`version` 和 `updated` 是可选的说明字段。以下地址仅用于演示，部署订阅前请换成实际可用的 DNS。

```json
{
  "version": "1",
  "updated": "2026-01-01",
  "servers": [
    {
      "id": "example-jp",
      "name": "示例 DNS",
      "primary": "192.0.2.1",
      "secondary": "192.0.2.2",
      "region": "日本",
      "description": "示例备注"
    }
  ]
}
```

每条记录的字段均使用字符串。必填项为非空的 `name` 和合法 IPv4 地址 `primary`。可选的 `secondary` 若填写，也必须是合法 IPv4 地址。省略 `id` 时由名称和主地址生成，`region` 默认为「远程」，`description` 默认为空。单条无效记录会被跳过，全部无效时更新失败。

## 本地构建与测试

使用 JDK 17、Android SDK Platform 35 和 NDK `26.3.11579264`。通过 Android Studio 配置 SDK 路径，或在 `local.properties` 中设置 `sdk.dir`。在项目根目录运行 PowerShell 命令。

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleRelease
```

- Debug 安装包位于 `app/build/outputs/apk/debug/app-debug.apk`。
- Release 启用 R8 和资源压缩，产物为 `app/build/outputs/apk/release/app-release-unsigned.apk`。安装或发布前需签名，并建议保存对应的 `app/build/outputs/mapping/release/mapping.txt`。
