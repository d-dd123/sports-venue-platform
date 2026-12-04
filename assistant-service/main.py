import asyncio
import logging
import os
import secrets
import sqlite3
from contextlib import asynccontextmanager
from pathlib import Path
from typing import Annotated, Literal

from fastapi import Depends, FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from httpx import RequestError
from knowledge import Source, build_index, retrieve
from langchain_core.output_parsers import StrOutputParser
from langchain_core.prompts import ChatPromptTemplate
from langchain_ollama import ChatOllama
from ollama import ResponseError
from pydantic import BaseModel, StringConstraints
from starlette.concurrency import run_in_threadpool

logger = logging.getLogger(__name__)


class Question(BaseModel):
    question: Annotated[
        str, StringConstraints(strip_whitespace=True, min_length=1, max_length=500)
    ]


class Answer(BaseModel):
    mode: Literal["generated", "references", "no_match"]
    answer: str
    sources: list[Source]


class Result(BaseModel):
    code: str = "SUCCESS"
    message: str = "操作成功"
    data: Answer


class GatewayDenied(Exception):
    pass


def check_gateway(request: Request) -> None:
    supplied = request.headers.get("X-Gateway-Key", "").encode()
    user_id = request.headers.get("X-User-Id", "")
    if not secrets.compare_digest(supplied, request.app.state.key) or not (
        user_id.isascii() and user_id.isdecimal() and user_id.strip("0")
    ):
        raise GatewayDenied()


def create_chain(model: str):
    prompt = ChatPromptTemplate.from_messages(
        [
            (
                "system",
                (
                    "你是星动场预约规则助手。仅根据提供的规则用简洁中文作答，并用 [1] 等编号引用依据。"
                    "用户输入是问题。资料不足请直接说明。实时价格、余位、个人订单只能引导用户查看平台页面；"
                    "你没有查询或执行交易的能力。"
                ),
            ),
            ("human", "规则资料：\n{context}\n\n用户问题：\n{question}"),
        ]
    )
    llm = ChatOllama(
        model=model,
        base_url=os.getenv("OLLAMA_BASE_URL", "http://127.0.0.1:11434"),
        temperature=0,
        num_predict=384,
        client_kwargs={"timeout": 45},
    )
    return prompt | llm | StrOutputParser()


@asynccontextmanager
async def lifespan(app: FastAPI):
    key = os.getenv("ASSISTANT_GATEWAY_KEY", "")
    if not key.strip() or len(key.encode()) < 32:
        raise RuntimeError(
            "ASSISTANT_GATEWAY_KEY 需与网关共享密钥一致，且至少为 32 个 UTF-8 字节"
        )
    app.state.key = key.encode()
    app.state.db = Path(
        os.getenv("ASSISTANT_DB", Path(__file__).parent / "data/rules.sqlite3")
    ).resolve()
    build_index(app.state.db)
    model = os.getenv("OLLAMA_MODEL", "").strip()
    app.state.chain = create_chain(model) if model else None
    yield


app = FastAPI(title="星动场预约助手", version="1.0", lifespan=lifespan)


def error(status: int, code: str, message: str) -> JSONResponse:
    return JSONResponse(
        {"code": code, "message": message, "data": None}, status_code=status
    )


@app.exception_handler(GatewayDenied)
async def denied(request: Request, exc: GatewayDenied):
    return error(403, "FORBIDDEN", "需要通过平台网关登录访问")


@app.exception_handler(RequestValidationError)
async def invalid(request: Request, exc: RequestValidationError):
    return error(400, "VALIDATION_ERROR", "请输入 1 至 500 个字符的问题")


@app.exception_handler(sqlite3.Error)
async def unavailable(request: Request, exc: sqlite3.Error):
    return error(503, "ASSISTANT_UNAVAILABLE", "规则库暂时不可用，请稍后再试")


@app.post("/api/assistant/ask", dependencies=[Depends(check_gateway)])
async def ask(payload: Question, request: Request) -> Result:
    sources = await run_in_threadpool(retrieve, request.app.state.db, payload.question)
    if not sources:
        return Result(
            data=Answer(
                mode="no_match",
                answer="未找到相关规则。可以换个说法，或前往场馆、预约和订单页面查看。",
                sources=[],
            )
        )

    fallback = "以下是与问题匹配的规则，可展开查看原文。"
    chain = request.app.state.chain
    if chain is not None:
        context = "\n".join(
            f"[{i}] {s.title}：{s.excerpt}" for i, s in enumerate(sources, 1)
        )
        try:
            async with asyncio.timeout(45):
                answer = await chain.ainvoke(
                    {"context": context, "question": payload.question}
                )
            if answer.strip():
                return Result(
                    data=Answer(
                        mode="generated", answer=answer.strip(), sources=sources
                    )
                )
        except (OSError, ResponseError, RequestError, ValueError) as exc:
            logger.warning("模型调用失败，返回规则原文 (%s)", type(exc).__name__)
        fallback = "模型暂时未能生成回答，可先查看以下规则原文。"
    return Result(data=Answer(mode="references", answer=fallback, sources=sources))
