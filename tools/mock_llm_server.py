# -*- coding: utf-8 -*-
"""本地 OpenAI 兼容模拟网关（仅用于开发期端到端验证，不随 App 发布）。

用法：python tools/mock_llm_server.py 8099
设备侧：adb reverse tcp:8099 tcp:8099，把 base_url 填 http://127.0.0.1:8099/v1
"""
import json
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer

QUESTIONS = {
    "questions": [
        {
            "question": "在 TCP 连接释放过程中，主动关闭方进入 TIME_WAIT 的直接目的是什么？",
            "options": ["等待最后的 ACK 可重传并让旧报文过期", "等待对方发送数据", "释放端口给新连接", "降低拥塞窗口"],
            "correct_index": 0,
            "explanation": "TIME_WAIT 等待 2MSL，保证最后 ACK 能到达，同时让旧连接报文在网络中消失，避免干扰四元组相同的新连接。",
            "difficulty": 3
        },
        {
            "question": "下列关于 InnoDB 二级索引的说法，正确的是？",
            "options": ["叶子节点直接存储整行数据", "叶子节点存储主键值，可能需要回表", "不支持范围查询", "每个表只能有一个二级索引"],
            "correct_index": 1,
            "explanation": "InnoDB 二级索引叶子存主键值，查询非覆盖列时需按主键回聚簇索引取整行，这就是回表。",
            "difficulty": 3
        },
        {
            "question": "训练 Transformer 时加入位置编码，是因为自注意力缺少什么能力？",
            "options": ["并行计算能力", "对序列顺序的感知", "非线性拟合能力", "参数共享能力"],
            "correct_index": 1,
            "explanation": "自注意力对位置是置换等变的，打乱顺序结果不变，必须额外注入位置信息，如正弦编码或 RoPE。",
            "difficulty": 3
        }
    ]
}


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length).decode("utf-8") if length else "{}"
        try:
            body = json.loads(raw)
        except Exception:
            body = {}
        messages = body.get("messages") or []
        last_user = ""
        for m in messages:
            if m.get("role") == "user":
                last_user = m.get("content", "")
        auth = self.headers.get("Authorization", "")

        if "命制" in last_user:
            content = json.dumps(QUESTIONS, ensure_ascii=False)
        elif "判定" in last_user or "学生作答" in last_user:
            content = json.dumps({"correct": True, "score": 1.0, "reason": "语义等价，判定正确"}, ensure_ascii=False)
        elif "题目：" in last_user or "已有要点" in last_user:
            content = "你错在把「回表」当成了索引内部行为：二级索引叶子只存主键，取非索引列必须回聚簇索引。记住：覆盖索引可避免回表。容易混淆的是聚簇索引本身不需要回表。"
        else:
            content = "pong"

        resp = {
            "id": "mock-1",
            "object": "chat.completion",
            "model": body.get("model", "mock"),
            "choices": [{"index": 0, "message": {"role": "assistant", "content": content}, "finish_reason": "stop"}],
            "usage": {"prompt_tokens": 10, "completion_tokens": 20, "total_tokens": 30},
        }
        payload = json.dumps(resp, ensure_ascii=False).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)
        print(f"[mock] path={self.path} auth={auth[:12]}… -> {content[:40]}…", flush=True)

    def log_message(self, fmt, *args):
        return


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8099
    print(f"mock LLM listening on 0.0.0.0:{port}", flush=True)
    HTTPServer(("0.0.0.0", port), Handler).serve_forever()
