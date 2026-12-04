# 预约规则 AI 助手

用户登录星动场后，从顶部导航或移动端菜单打开「预约助手」，可以问“已经付款还能退款吗？”“最远能提前几天订场？”等问题。页面展示答案、相关规则原文及对应的业务接口。每次提问独立处理。

## 一次提问如何得到回答

1. Vue 页面复用项目的 `httpClient`，向网关发送 `POST /api/assistant/ask`。Gateway 沿用 JWT、Redis 会话和账号状态检查，再将用户身份和网关密钥转发给 FastAPI。浏览器只需要用户的访问令牌。
2. FastAPI 验证可信网关和用户身份，校验问题长度。SQLite 保存助手自己的规则索引。启动时从 `rules.json` 在一个事务内重建索引，重复启动可覆盖已修改或删除的规则。
3. 检索器把中文拆成相邻双字词，将英文错误码保留为完整词，用 FTS5 搜索标题和常见问法，按 BM25 取最多三条规则。首版只有七个主题，采用词法检索便于检查每次命中的原因，也省去了部署嵌入模型的步骤。命中质量依赖关键词，可用真实提问的改写来评估。
4. 配置模型后，LangChain 将问题和命中规则传给 Ollama，要求模型用中文回答并引用编号。界面的资料编号和原文由后端根据实际命中生成。模型未配置、连接失败或生成超过 45 秒时，页面直接展示规则。零命中时返回换种问法的提示。
5. 实时余位、价格和个人订单进度分别在现有场馆和订单页面查询。助手只读取自己的规则库，本版本只支持规则问答，提问和身份信息均不写入 SQLite。

比如已经付款的用户问退款条件，检索应优先返回“已支付预约的取消与退款”。依据来自 booking-service 的支付后取消接口：预约须已确认，且提交时仍早于首片开始前两小时。未支付订单走 order-service 的待支付取消流程。维护这两条资料时应分别核对其接口和实现。

## 本地运行

**准备平台。** 使用项目现有的本地配置启动 MySQL、Redis、user-service（8081）和 gateway-service（8080），确保可以注册或登录。使用场馆或交易页面时，还需要启动相应业务服务。助手使用独立 Python 进程，默认监听 8085。

**安装 Python 依赖。** 从仓库根目录执行。示例使用 Python 3.12，SQLite 需要启用 FTS5。

```sh
cd assistant-service
python3.12 -m venv .venv
source .venv/bin/activate
python -m pip install -r requirements.txt
```

**连接模型。** 有 Ollama 环境时，启动本地 Ollama 并执行以下命令。模型名必须与已下载的标签相同，示例可替换为本机可运行的中文指令模型。

```sh
ollama pull qwen2.5:3b
export OLLAMA_MODEL=qwen2.5:3b
```

默认连接 `http://127.0.0.1:11434`。如使用另一台自管推理服务器，可设置 `OLLAMA_BASE_URL`。问题和命中规则会发送到该地址。省略 `OLLAMA_MODEL` 可先验收检索与页面。

**启动助手。** 在服务端环境配置 `ASSISTANT_GATEWAY_KEY`，值与已有网关配置 `security.gateway.gateway-key` 完全一致（至少 32 个 UTF-8 字节）。例如在 Bash 终端交互输入后启动：

```bash
read -rs -p '输入本地网关共享密钥：' ASSISTANT_GATEWAY_KEY
echo
export ASSISTANT_GATEWAY_KEY
python -m uvicorn main:app --host 127.0.0.1 --port 8085
```

默认索引文件为 `assistant-service/data/rules.sqlite3`。可通过 `ASSISTANT_DB` 指定助手独占的文件路径。多主机部署时，将网关的 `ASSISTANT_SERVICE_URI` 指向服务内网地址，并将助手监听在对应内网接口。

**启动前端。** 在另一个终端的仓库根目录执行：

```sh
cd frontend
npm ci
VITE_API_PROXY_TARGET=http://127.0.0.1:8080 npm run dev
```

打开 Vite 输出的地址，登录后进入「预约助手」。通过网关调试 HTTP 接口也可使用以下命令，其中 `ACCESS_TOKEN` 是测试账号登录取得的访问令牌。

```sh
curl -sS http://127.0.0.1:8080/api/assistant/ask \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{"question":"已付款的预约可以退款吗？"}'
```

成功响应的 `data.mode` 为 `generated`（生成答案）、`references`（直接展示资料）或 `no_match`（缺少资料）。检查 `data.sources[0].excerpt` 可以核对检索到的规则。验收生成模式时，先确认 `ollama list` 能看到配置的模型，再检查 `data.mode` 和回答中的截止条件。[完整 HTTP 契约](openapi.yaml)

## 维护与验证

- 新增或修改一条规则时，在 `rules.json` 填写用户能读懂的标题、真实提问常用词、业务接口来源和正文。根据当前接口核实时间、金额、状态和权限条件，重启助手即可重建索引。
- 在 `tests/test_assistant.py` 加入代表性问法，检查第一条命中的规则。将“已支付退款”和“未支付取消”、“可查看日期”和“可下单日期”分别验收。生成质量需要针对实际配置的模型检查。
- 在已激活虚拟环境的 `assistant-service` 目录运行 `python -m unittest discover -s tests -v`。在 `frontend` 目录运行 `npm run type-check` 和 `npm run build`。
- 下一步若要回答“周六哪片场地有空”，可在用户选定场馆和日期后，以当前用户身份调用网关的只读余位接口。将查询时间和返回的时段展示给用户，避免把会随时变化的库存或价格写进规则库。
