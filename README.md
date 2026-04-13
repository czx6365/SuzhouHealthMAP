# 苏州市体检地图系统

基于 Spring Boot + MySQL 的苏州市体检地图系统，用于导入体检单位 Excel 数据、调用高德地图进行地理编码、保留失败记录并在地图上展示成功点位。

## 功能说明

- 上传 `.xlsx` Excel 文件
- 自动读取首个有效工作表
- 提取 `orgCode`、`orgName`、`checkupCount`
- 使用“苏州 + 单位名称”进行地理编码
- 将成功和失败记录都保存到 MySQL
- 支持查询失败记录并手工修正地址
- 支持重新执行地理编码
- 在高德地图上展示成功点位
- 根据体检人数动态调整红色圆点大小
- 支持清空全部导入数据

## 技术栈

- Java 21
- Spring Boot 3.x
- Spring Web
- Spring Data JPA
- MySQL 8.x
- Maven
- Apache POI
- HTML + CSS + JavaScript
- 高德地图 JS API
- 高德地图 Web Service API

## 项目结构

```text
suzhou-healthmap/
├─ init.sql
├─ pom.xml
├─ README.md
└─ src/
   └─ main/
      ├─ java/
      │  └─ com/
      │     └─ example/
      │        └─ healthmap/
      │           ├─ HealthMapApplication.java
      │           ├─ config/
      │           ├─ controller/
      │           ├─ dto/
      │           ├─ entity/
      │           ├─ exception/
      │           ├─ repository/
      │           └─ service/
      └─ resources/
         ├─ application.yml
         ├─ schema.sql
         └─ static/
            ├─ app.js
            ├─ index.html
            ├─ manual.html
            ├─ manual.js
            ├─ map.html
            ├─ map.js
            └─ style.css
```

## 启动前准备

### 1. 初始化数据库

首次执行一次：

```sql
SOURCE /你的项目路径/init.sql;
```

也可以直接将 `init.sql` 中的内容复制到 MySQL Workbench 执行。

### 2. 配置 `application.yml`

请至少确认这些配置：

- `spring.datasource.username`
- `spring.datasource.password`
- `amap.web-service-key`
- `amap.js-key`

也可以通过环境变量覆盖：

- `AMAP_WEB_SERVICE_KEY`
- `AMAP_JS_KEY`

### 3. 高德 Key 说明

通常需要两个 Key：

- 一个用于后端地理编码的高德 Web Service Key
- 一个用于前端地图展示的高德 JS Key

如果你使用同一个 Key，请确认该 Key 同时具备 Web 服务和 JS API 的权限。

## 运行项目

当前目录包含中文路径时，`mvn spring-boot:run` 可能出现 classpath 问题。建议使用下面的方式：

```bash
mvn -DskipTests package
java -jar target/suzhou-healthmap-1.0.0.jar --spring.datasource.username=你的用户名 --spring.datasource.password=你的密码
```

启动后访问：

- 首页：`http://localhost:8080/index.html`
- 地图页：`http://localhost:8080/map.html`
- 手工修正页：`http://localhost:8080/manual.html`

## 打包

```bash
mvn clean package
java -jar target/suzhou-healthmap-1.0.0.jar
```

## 接口列表

- `POST /api/import/excel`
- `GET /api/orgs`
- `GET /api/orgs/{id}`
- `GET /api/orgs/map-data`
- `GET /api/orgs/failed`
- `PUT /api/orgs/{id}/manual-address`
- `POST /api/orgs/{id}/re-geocode`
- `POST /api/orgs/{id}/manual-address/re-geocode`
- `DELETE /api/orgs/all`
- `GET /api/public-config`

## Excel 格式说明

当前 Excel 列定义：

1. 第 1 列：单位编码
2. 第 2 列：单位名称
3. 第 3 列：体检人数

代码已经为后续扩展地址列预留：

- `inputAddress`：预留给未来 Excel 地址列
- `manualAddress`：用于手工修正地址
- 地理编码优先级：`manualAddress -> inputAddress -> orgName`

也就是说，后续只要在导入时补上 `inputAddress`，系统就会自动优先使用地址字段。

## 说明

- 地理编码失败的记录不会丢失，仍会保存到数据库。
- `/api/orgs/map-data` 只返回坐标有效且编码成功的记录。
- 如果未配置高德 Key，导入不会中断，但记录会被标记为编码失败。
- 仅保存手工地址不会立即刷新坐标，需要点击“重新编码”或“保存并重新编码”。
