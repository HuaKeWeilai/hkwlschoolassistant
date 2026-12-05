# 课表分享服务（方案二，可选）

只在编译时用了 `-PshareMode=server` 的 App 会用到这套接口。**不部署它，App 的其他功能照常能用**，离线方案也照常能用，只是点「分享课表」会提示失败。

零依赖，只用 Node 内置模块，不需要 `npm install`。

## 接口

默认挂在 `https://school.hkwl1.cn/campus/`，只接管这个前缀，同域其他站点完全不受影响。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/campus/api/timetable` | body 是课表 JSON，返回 `{"code":"xxxxxxxx","url":"..."}` |
| GET | `/campus/api/timetable/{code}` | 返回课表 JSON，不存在 404 |
| GET | `/campus/{code}` | 浏览器预览页 |
| GET | `/campus/` | 一句说明页 |

编号 8 位 Base62，剔除 0/O/1/l/I 等手输易错字符，区分大小写。数据落盘在 `DATA_DIR/<code>.json`，不写数据库。

## 环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `PORT` | `3001` | 监听端口，只绑 `127.0.0.1`，对外由 nginx 反代 |
| `DATA_DIR` | `/var/lib/hkwl-school` | 课表 JSON 目录，启动时自动创建 |
| `BASE_URL` | `https://school.hkwl1.cn` | 域名，**不要带结尾斜杠** |
| `PATH_PREFIX` | `/campus` | 子路径前缀，返回给 App 的链接会拼上它 |

`BASE_URL + PATH_PREFIX` 必须和 App 里的 `SHARE_BASE` 完全一致，否则 App 拿到的链接打不开。

## 部署（Debian 12 / 已有 nginx）

1）放代码、建数据目录

```bash
mkdir -p /opt/hkwl-school /var/lib/hkwl-school
cp server.js /opt/hkwl-school/
```

2）证书。如果 `school.hkwl1.cn` 已有证书（`ls /etc/letsencrypt/live/school.hkwl1.cn`）就跳过，没有才签：

```bash
certbot --nginx -d school.hkwl1.cn
```

3）挂子路径。**不要新建 server 块，也不要覆盖现有的 `location /`**，只把 `hkwl-school.nginx.conf` 里的两个 `location` 贴进现有 `school.hkwl1.cn` 的 `server { }`，`limit_req_zone` 那行贴到 `nginx.conf` 的 `http { }` 里。

```bash
nginx -t && systemctl reload nginx
```

4）跑 systemd 服务（`/etc/systemd/system/hkwl-school.service`）

```ini
[Unit]
Description=HKWL timetable share
After=network.target

[Service]
Type=simple
WorkingDirectory=/opt/hkwl-school
ExecStart=/usr/bin/node /opt/hkwl-school/server.js
Environment=PORT=3001
Environment=DATA_DIR=/var/lib/hkwl-school
Environment=BASE_URL=https://school.hkwl1.cn
Environment=PATH_PREFIX=/campus
Restart=always
RestartSec=3
User=www-data
Group=www-data

[Install]
WantedBy=multi-user.target
```

```bash
chown -R www-data:www-data /var/lib/hkwl-school
systemctl daemon-reload
systemctl enable --now hkwl-school
systemctl status hkwl-school --no-pager
```

5）自测

```bash
curl -s -X POST https://school.hkwl1.cn/campus/api/timetable \
  -H 'Content-Type: application/json' \
  -d '{"periods":[{"label":"第1节","start":"08:00","end":"08:45"}],"lessons":[{"day":1,"period":1,"week":0,"name":"数学"}]}'

# 返回 {"code":"Ab3dEf7h","url":"https://school.hkwl1.cn/campus/Ab3dEf7h"} 之类
curl -s https://school.hkwl1.cn/campus/api/timetable/Ab3dEf7h
```

浏览器打开 `https://school.hkwl1.cn/campus/Ab3dEf7h` 应该能看到排版好的课表页。

## 运维

- 备份：整个 `/var/lib/hkwl-school` 拷走即可，一个文件一份课表
- 清理：按修改时间删旧的，例如保留 90 天
  ```bash
  find /var/lib/hkwl-school -name '*.json' -mtime +90 -delete
  ```
- 限流：nginx 里已按 IP 限了 10 次/分钟的写入，够一个班用；要放宽改 `limit_req` 那行
- 内容：没有任何鉴权，编号即密码，请不要分享含私人信息的课表
