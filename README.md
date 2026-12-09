# AI Service Desk

基于 Spring Boot 和 Spring AI 构建的智能客服与工单管理系统，集成 AI 智能问答、人工客服、工单流转及实时消息通知，支持用户、客服和管理员三种角色。

## 技术栈

`Java 17` `Spring Boot 4.1.3` `MyBatis-Plus` `MySQL` `Redis` `Spring AI` `JWT` `WebSocket` `SSE`

## 核心功能

- **工单管理：** 实现工单创建、查询、分配、转派、处理及确认等业务流程，支持基于最小负载的自动分配策略。
- **身份认证：** 基于 JWT 实现用户认证与权限控制，设计 Token 滑动续签机制。
- **AI 智能客服：** 基于 Spring AI 实现多轮对话，支持流式与非流式两种回复模式。
- **RAG 知识库：** 基于 BGE-M3、SimpleVectorStore 实现知识检索与上下文增强。
- **Tool Calling：** 封装后端业务工具，实现大语言模型与业务系统交互。
- **实时通信：** 基于 SSE 实现 AI 流式输出，利用 WebSocket 实现实时消息通知。

## 前端展示界面
<img width="548" height="436" alt="image" src="https://github.com/user-attachments/assets/4ca253b4-7501-4cc5-9959-9f6997ac9229" />
<img width="1271" height="623" alt="image" src="https://github.com/user-attachments/assets/8b911de1-004f-4155-a6e6-775c56c00049" />
<img width="1275" height="614" alt="image" src="https://github.com/user-attachments/assets/c3574559-2434-42c6-9649-23cfceb62cd5" />
<img width="1274" height="611" alt="image" src="https://github.com/user-attachments/assets/df6ae474-7618-488d-9319-e63442912679" />


## AI 对话模式

| 模式 | 支持能力 |
|---|---|
| 非流式 | RAG 知识检索、Tool Calling |
| 流式 | SSE 流式输出 |

注：流式回复暂未集成 RAG 与 Tool Calling。

## 项目运行

**环境要求：** JDK 17、Maven 3.8.8+、MySQL、Redis。

1. 克隆项目：

```bash
git clone https://github.com/Summerwild-dev/ai-service-desk.git
```

2. 配置数据库、Redis 及大模型 API 参数。
3. 配置本地开发环境文件 `application-dev.yml`。
4. 启动 Spring Boot 项目。

默认端口：`8083`。

## 项目地址

[GitHub - AI Service Desk](https://github.com/Summerwild-dev/ai-service-desk)
