import os
import secrets
import sqlite3
import tempfile
import unittest
from pathlib import Path
from unittest.mock import AsyncMock, patch

from fastapi.testclient import TestClient
from knowledge import build_index
from langchain_core.language_models.fake_chat_models import FakeListChatModel
from main import app


class AssistantTest(unittest.TestCase):
    def setUp(self):
        temporary = self.enterContext(tempfile.TemporaryDirectory())
        self.db = Path(temporary) / "rules.db"
        key = secrets.token_hex(32)
        self.enterContext(
            patch.dict(
                os.environ,
                {
                    "ASSISTANT_GATEWAY_KEY": key,
                    "ASSISTANT_DB": str(self.db),
                    "OLLAMA_MODEL": "",
                },
            )
        )
        self.client = self.enterContext(TestClient(app))
        self.headers = {"X-Gateway-Key": key, "X-User-Id": "42"}

    def ask(self, question, headers=None):
        return self.client.post(
            "/api/assistant/ask",
            json={"question": question},
            headers=self.headers if headers is None else headers,
        )

    def test_requires_trusted_gateway_and_identity(self):
        for headers in [
            {},
            {"X-User-Id": "42"},
            {"X-Gateway-Key": self.headers["X-Gateway-Key"]},
        ]:
            self.assertEqual(self.ask("订场", headers).status_code, 403)

    def test_question_validation(self):
        for question in ("   ", "订" * 501):
            response = self.ask(question)
            self.assertEqual(response.status_code, 400)
            self.assertEqual(response.json()["code"], "VALIDATION_ERROR")

    def test_ranked_references(self):
        for question, expected in [
            ("提前几天订场？", "提前预约与连续时间片"),
            ("已经付款还能退款吗？", "已支付预约的取消与退款"),
            ("订单多久不付款会关闭？", "付款期限和超时关单"),
        ]:
            data = self.ask(question).json()["data"]
            self.assertEqual(data["mode"], "references")
            self.assertEqual(data["sources"][0]["title"], expected)

    def test_unrelated_question_skips_model(self):
        app.state.chain = AsyncMock()
        data = self.ask("明天天气怎么样？").json()["data"]
        self.assertEqual(data["mode"], "no_match")
        self.assertEqual(data["sources"], [])
        app.state.chain.ainvoke.assert_not_awaited()

    def test_langchain_prompt_and_response(self):
        from main import create_chain

        answer = "已确认的预约需要提前超过两小时申请退款。[1]"
        chat = FakeListChatModel(responses=[answer])
        with (
            patch("main.ChatOllama", return_value=chat),
            patch.object(
                chat.__class__, "_agenerate", wraps=chat._agenerate
            ) as generate,
        ):
            app.state.chain = create_chain("test")
            data = self.ask("已经付款还能退款吗？").json()["data"]
            self.assertEqual(data["mode"], "generated")
            self.assertEqual(data["answer"], answer)
            messages = generate.await_args.args[0]
            self.assertIn("已经付款还能退款吗？", messages[-1].content)
            self.assertIn(data["sources"][0]["excerpt"], messages[-1].content)
            self.assertNotIn(self.headers["X-Gateway-Key"], str(messages))

    def test_model_timeout_keeps_evidence(self):
        app.state.chain = AsyncMock()
        app.state.chain.ainvoke.side_effect = TimeoutError()
        data = self.ask("付款期限").json()["data"]
        self.assertEqual(data["mode"], "references")
        self.assertIn("15 分钟", data["sources"][0]["excerpt"])

    def test_reindex_replaces_old_rules_and_handles_unavailable_db(self):
        with sqlite3.connect(self.db) as db:
            db.execute("INSERT INTO rule_index (topics) VALUES ('obsolete')")
        db.close()
        build_index(self.db)
        self.assertEqual(self.ask("obsolete").json()["data"]["sources"], [])
        self.db.unlink()
        self.assertEqual(self.ask("订场").status_code, 503)

    def test_missing_key_stops_startup(self):
        with (
            patch.dict(os.environ, {"ASSISTANT_GATEWAY_KEY": ""}),
            self.assertRaises(RuntimeError),
            TestClient(app),
        ):
            pass
