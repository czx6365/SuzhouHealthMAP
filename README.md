# 苏州市体检地图系统

基于 Spring Boot 3 + MySQL 8 + 高德地图的体检单位地图系统，用于导入 Excel、执行地理编码、保留失败记录、人工修正地址，并在地图上展示可用点位。

## 功能概览

- Excel 导入体检单位数据
- 调用高德 Web Service Key 进行地理编码
- 地理编码失败记录保留，可在手工修正页重新处理
- 地图页按体检人数展示点位大小
- 指定医院以蓝色三角单独高亮展示

## 运行环境

部署前请先准备：

- JDK 21
- Maven 3.9+
- MySQL 8.x
- 高德地图 `JS API Key`
- 高德地图 `Web Service Key`

建议确认以下命令可用：

```bash
java -version
mvn -version
mysql --version
```

## 项目结构

```text
src/main/java                  后端代码
src/main/resources/application.yml   应用配置
src/main/resources/schema.sql        表结构
src/main/resources/static/           前端页面和脚本
init.sql                             初始化数据库脚本
```

## 配置说明

### 1. 初始化数据库

首次部署时执行：

```sql
SOURCE /你的项目路径/init.sql;
```

`init.sql` 会完成两件事：

- 创建数据库 `suzhou_health_map`
- 创建业务表 `health_org_record`

如果你不方便使用 `SOURCE`，也可以直接把 [init.sql](/c:/Users/16973/Desktop/苏州市体检地图/init.sql) 的内容复制到 MySQL 客户端执行。

### 2. 修改应用配置

主要配置文件是 [application.yml](/c:/Users/16973/Desktop/苏州市体检地图/src/main/resources/application.yml)。

至少要确认以下配置：

- `spring.datasource.url`
- `spring.datasource.username`
- `spring.datasource.password`
- `amap.js-key`
- `amap.web-service-key`

建议把敏感配置改成环境变量方式，不要把真实密码和 Key 长期写死在仓库里。

推荐环境变量：

```bash
AMAP_JS_KEY=你的高德JSKey
AMAP_WEB_SERVICE_KEY=你的高德WebServiceKey
```

如果你的高德 JS Key 开启了安全密钥，还需要：

```bash
AMAP_JS_SECURITY_CODE=你的安全密钥
```

### 3. 高德 Key 使用说明

这个项目通常需要两类 Key：

- 前端地图展示使用 `JS API Key`
- 后端地理编码使用 `Web Service Key`

如果你只准备使用一个 Key，也要确认它同时具备这两种能力，否则会出现以下情况：

- 地图页面能打开，但导入后无法地理编码
- 导入能成功编码，但前端地图底图无法加载

## 本地部署

### 1. 创建数据库并导入表结构

```bash
mysql -u root -p < init.sql
```

或者进入 MySQL 后执行：

```sql
SOURCE /你的项目路径/init.sql;
```

### 2. 配置数据库和高德 Key

优先推荐环境变量方式。

Windows PowerShell 示例：

```powershell
$env:AMAP_JS_KEY="你的高德JSKey"
$env:AMAP_WEB_SERVICE_KEY="你的高德WebServiceKey"
$env:AMAP_JS_SECURITY_CODE="你的高德安全密钥"
```

Linux/macOS 示例：

```bash
export AMAP_JS_KEY=你的高德JSKey
export AMAP_WEB_SERVICE_KEY=你的高德WebServiceKey
export AMAP_JS_SECURITY_CODE=你的高德安全密钥
```

### 3. 打包项目

当前项目目录包含中文路径。为了避免 `mvn spring-boot:run` 在部分环境下出现 classpath 或编码问题，建议直接打包后运行：

```bash
mvn clean package -DskipTests
```

打包成功后会生成：

```text
target/suzhou-healthmap-1.0.0.jar
```

### 4. 启动项目

最简单的启动方式：

```bash
java -jar target/suzhou-healthmap-1.0.0.jar
```

如果你不想改配置文件，也可以在启动时覆盖数据库参数：

```bash
java -jar target/suzhou-healthmap-1.0.0.jar ^
  --spring.datasource.url=jdbc:mysql://127.0.0.1:3306/suzhou_health_map?useUnicode=true^&characterEncoding=utf8^&serverTimezone=Asia/Shanghai^&useSSL=false^&allowPublicKeyRetrieval=true ^
  --spring.datasource.username=root ^
  --spring.datasource.password=你的密码
```

Linux/macOS 写法：

```bash
java -jar target/suzhou-healthmap-1.0.0.jar \
  --spring.datasource.url="jdbc:mysql://127.0.0.1:3306/suzhou_health_map?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true" \
  --spring.datasource.username=root \
  --spring.datasource.password=你的密码
```

### 5. 验证是否启动成功

启动后默认端口为 `8080`，可访问：

- 首页：`http://localhost:8080/index.html`
- 地图页：`http://localhost:8080/map.html`
- 手工修正页：`http://localhost:8080/manual.html`
- 配置接口：`http://localhost:8080/api/public-config`

如果能打开 `index.html` 和 `map.html`，说明静态资源服务正常。

## 服务器部署

下面给一个最常见的 Linux 服务器部署流程。

### 1. 上传项目并打包

在服务器安装 JDK 21、Maven、MySQL 后：

```bash
git clone 你的仓库地址 suzhou-healthmap
cd suzhou-healthmap
mvn clean package -DskipTests
```

### 2. 初始化数据库

```bash
mysql -u root -p < init.sql
```

### 3. 配置环境变量

建议写入用户的 shell 配置文件，或者 systemd 的服务文件中：

```bash
export AMAP_JS_KEY=你的高德JSKey
export AMAP_WEB_SERVICE_KEY=你的高德WebServiceKey
export AMAP_JS_SECURITY_CODE=你的高德安全密钥
```

### 4. 后台启动

用 `nohup` 启动：

```bash
nohup java -jar target/suzhou-healthmap-1.0.0.jar \
  --spring.datasource.username=root \
  --spring.datasource.password=你的密码 \
  > app.log 2>&1 &
```

查看日志：

```bash
tail -f app.log
```

### 5. 使用 systemd 托管

更稳妥的方式是用 systemd。示例服务文件：

```ini
[Unit]
Description=Suzhou Health Map
After=network.target mysql.service

[Service]
Type=simple
WorkingDirectory=/opt/suzhou-healthmap
Environment=AMAP_JS_KEY=你的高德JSKey
Environment=AMAP_WEB_SERVICE_KEY=你的高德WebServiceKey
Environment=AMAP_JS_SECURITY_CODE=你的高德安全密钥
ExecStart=/usr/bin/java -jar /opt/suzhou-healthmap/target/suzhou-healthmap-1.0.0.jar --spring.datasource.username=root --spring.datasource.password=你的密码
Restart=always
RestartSec=5
User=root

[Install]
WantedBy=multi-user.target
```

加载并启动：

```bash
sudo systemctl daemon-reload
sudo systemctl enable suzhou-healthmap
sudo systemctl start suzhou-healthmap
sudo systemctl status suzhou-healthmap
```

## Nginx 反向代理

如果你要对外发布，建议在前面加 Nginx。

示例配置：

```nginx
server {
    listen 80;
    server_name 你的域名或服务器IP;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

如果高德 JS Key 开启了域名白名单，需要把实际访问域名加入白名单；如果你是 IP 访问，就把对应 IP 或允许规则加进去。

## 使用流程

1. 打开 `index.html`
2. 上传 Excel 文件
3. 查看导入结果
4. 如果有编码失败记录，进入 `manual.html` 修正地址
5. 打开 `map.html` 查看地图点位

## Excel 格式要求

当前导入逻辑默认读取三列：

1. 第 1 列：单位编码
2. 第 2 列：单位名称
3. 第 3 列：体检人数

当前代码已经为后续扩展预留字段：

- `inputAddress`：后续可从 Excel 中补充地址列
- `manualAddress`：手工修正地址
- 地理编码优先级：`manualAddress -> inputAddress -> orgName`

也就是说，后续如果 Excel 增加地址列，系统可以优先按地址做地理编码，而不是只按单位名称检索。

## 接口列表

- `POST /api/import/excel`
- `GET /api/orgs`
- `GET /api/orgs/{id}`
- `GET /api/orgs/map-data`
- `GET /api/orgs/failed`
- `PUT /api/orgs/{id}/manual-address`
- `POST /api/orgs/{id}/re-geocode`
- `POST /api/orgs/{id}/manual-address/re-geocode`
- `POST /api/orgs/failed/re-geocode`
- `DELETE /api/orgs/all`
- `GET /api/public-config`

## 常见问题

### 1. 地图底图不显示

通常检查以下几项：

- `AMAP_JS_KEY` 是否正确
- 是否配置了 `AMAP_JS_SECURITY_CODE`
- 高德控制台是否给 JS Key 开通了 Web 端 JS API
- 域名白名单是否匹配当前访问地址

### 2. 导入后全部显示编码失败

优先检查：

- `AMAP_WEB_SERVICE_KEY` 是否正确
- 高德 Web Service 是否开通
- 服务器网络是否能访问 `https://restapi.amap.com`

### 3. 地图页能打开，但没有点位

这通常说明：

- 数据已导入，但地理编码没有成功
- 当前筛选条件把数据过滤掉了
- 数据库里经纬度为空

### 4. `mvn spring-boot:run` 在中文路径下异常

当前项目在中文目录下时，部分环境会遇到 classpath 或编码问题。建议统一采用：

```bash
mvn clean package -DskipTests
java -jar target/suzhou-healthmap-1.0.0.jar
```

## 说明

- 地理编码失败记录不会丢失，仍会保存到数据库
- `/api/orgs/map-data` 只返回坐标有效且编码成功的记录
- 仅保存手工地址不会立即刷新坐标，需要点击“重新编码”或“保存并重新编码”
