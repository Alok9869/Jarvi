#!/usr/bin/env python3
"""Creates a tiny random-weight Llama-architecture GGUF for testing the native inference path.

The weights are random, so the text it produces is meaningless; what matters is that loading,
chat templating, tokenisation, decoding, sampling, streaming and cancellation all run for real.
Usage: make_tiny_model.py <llama.cpp checkout> <output.gguf>
"""
import sys
from pathlib import Path

import numpy as np

llama_dir, out = Path(sys.argv[1]), sys.argv[2]
sys.path.insert(0, str(llama_dir / "gguf-py"))
import gguf  # noqa: E402

vocab_src = gguf.GGUFReader(str(llama_dir / "models" / "ggml-vocab-llama-spm.gguf"))

n_embd, n_head, n_head_kv, n_ff, n_layer, n_ctx = 64, 4, 2, 128, 2, 2048
head_dim = n_embd // n_head

w = gguf.GGUFWriter(out, "llama")
w.add_name("JARVIS tiny test model")
w.add_context_length(n_ctx)
w.add_embedding_length(n_embd)
w.add_block_count(n_layer)
w.add_feed_forward_length(n_ff)
w.add_head_count(n_head)
w.add_head_count_kv(n_head_kv)
w.add_rope_dimension_count(head_dim)
w.add_layer_norm_rms_eps(1e-5)
w.add_rope_freq_base(10000.0)
w.add_file_type(gguf.LlamaFileType.ALL_F32)

# Copy the tokenizer verbatim from the vocab-only model.
n_vocab = 0
for field in vocab_src.fields.values():
    if not field.name.startswith("tokenizer."):
        continue
    t = field.types[0]
    if t == gguf.GGUFValueType.ARRAY:
        sub = field.types[-1]
        if sub == gguf.GGUFValueType.STRING:
            vals = [bytes(field.parts[i]).decode("utf-8", errors="replace") for i in field.data]
        else:
            vals = [field.parts[i].tolist()[0] for i in field.data]
        w.add_array(field.name, vals)
        if field.name == "tokenizer.ggml.tokens":
            n_vocab = len(vals)
    elif t == gguf.GGUFValueType.STRING:
        w.add_string(field.name, bytes(field.parts[field.data[0]]).decode("utf-8"))
    else:
        w.add_key_value(field.name, field.parts[field.data[0]].tolist()[0], t)
w.add_chat_template(
    "{% for m in messages %}{{'<|im_start|>' + m['role'] + '\\n' + m['content'] + '<|im_end|>\\n'}}{% endfor %}"
    "{% if add_generation_prompt %}{{'<|im_start|>assistant\\n'}}{% endif %}"
)

rng = np.random.default_rng(0)
def t(name, *shape, scale=0.02):
    w.add_tensor(name, (rng.standard_normal(shape) * scale).astype(np.float32))

t("token_embd.weight", n_vocab, n_embd)
for i in range(n_layer):
    w.add_tensor(f"blk.{i}.attn_norm.weight", np.ones(n_embd, dtype=np.float32))
    t(f"blk.{i}.attn_q.weight", n_embd, n_embd)
    t(f"blk.{i}.attn_k.weight", n_head_kv * head_dim, n_embd)
    t(f"blk.{i}.attn_v.weight", n_head_kv * head_dim, n_embd)
    t(f"blk.{i}.attn_output.weight", n_embd, n_embd)
    w.add_tensor(f"blk.{i}.ffn_norm.weight", np.ones(n_embd, dtype=np.float32))
    t(f"blk.{i}.ffn_gate.weight", n_ff, n_embd)
    t(f"blk.{i}.ffn_up.weight", n_ff, n_embd)
    t(f"blk.{i}.ffn_down.weight", n_embd, n_ff)
w.add_tensor("output_norm.weight", np.ones(n_embd, dtype=np.float32))
t("output.weight", n_vocab, n_embd)

w.write_header_to_file()
w.write_kv_data_to_file()
w.write_tensors_to_file()
w.close()
print(f"wrote {out}: vocab={n_vocab}")
