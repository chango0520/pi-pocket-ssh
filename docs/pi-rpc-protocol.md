# Pi RPC Protocol Reference (Verified for Pi 1.x)

Canonical docs:
- https://docs.pi.dev/latest/rpc
- https://docs.pi.dev/latest/rpc-commands
- https://docs.pi.dev/latest/json

## Framing Rules
- Strict JSONL over `stdin` / `stdout`.
- Each record is one JSON object terminated by LF (`\n`).
- Read `stdout` as a **byte stream** and split ONLY on `0x0A` (`\n`), stripping an optional preceding `0x0D` (`\r`).
- Never use readers that split on Unicode line/paragraph separators (`U+2028`, `U+2029`).
- Read `stdout` continuously to avoid pipe backpressure stalling Pi.
- `stderr` is diagnostics only; never parse it as protocol data.

## Record Families
1. Command (`stdin`): `{"id":"req-1","type":"get_state"}`
2. Response (`stdout`): `{"id":"req-1","type":"response","command":"get_state","success":true,"data":{...}}`
3. Session events (`stdout`, no command ID except `bash_execution_update`):
   - Agent/Turn: `agent_start`, `agent_end` (`messages`, `willRetry`), `agent_settled` (`aborted`), `turn_start`, `turn_end`
   - Messages: `message_start`, `message_update` (`usage`, `assistantMessageEvent`), `message_end` (authoritative)
   - Streaming deltas in `assistantMessageEvent`: `text_start`/`text_delta`/`text_end`, `thinking_start`/`thinking_delta`/`thinking_end`, `toolcall_start`/`toolcall_delta`/`toolcall_end`, `done`, `error`
   - Tools: `tool_execution_start`, `tool_execution_update`, `tool_execution_end`
   - Queue/State: `queue_update`, `thinking_level_changed`, `session_info_changed`, `entry_appended`
   - Compaction/Retry: `compaction_start`, `compaction_end`, `auto_retry_start`, `auto_retry_end`
   - RPC-only: `bash_execution_update`, `extension_error`
4. Extension UI (bidirectional): `extension_ui_request` ↔ `extension_ui_response`

## Core Commands Used by V1
- `prompt` (`message`, optional `streamingBehavior`: `"steer"` | `"followUp"`)
- `steer`, `follow_up`, `abort`, `clear_queue`, `new_session`
- `get_state`, `get_messages`, `get_session_stats`
- `get_available_models`, `set_model` (`provider`, `modelId`), `cycle_model`
- `get_available_thinking_levels`, `set_thinking_level` (`level`)
- `compact`, `bash` (`command`, optional `excludeFromContext`)
- `switch_session` (`sessionPath`), `set_session_name` (`name`)
- `get_commands`
