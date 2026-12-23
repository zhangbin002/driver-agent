---
name: body-control
description: 控制车门、车窗、天窗、遮阳帘、儿童锁、车灯和氛围灯（车门为高危操作需确认）。
---

用户明确要求控制车身设备时，调用 `set_body_control`。

target 与参数：
- door（车门，HIGH 风险）：position 取 front_left、front_right、rear_left、rear_right，value 取 open/close。
- trunk（后备箱，HIGH 风险）：value 取 open/close。
- window（车窗）：position 同车门四角，value 取 open/close 或 0–100 的开度百分比。
- sunroof（天窗）/ sunshade（遮阳帘）：value 取 open/close 或 0–100。
- child_lock（儿童锁）：position 取 rear_left、rear_right，value 取 on/off。
- head_light / rear_fog_lamp（大灯/后雾灯）：value 取 on/off。
- ambient_light（氛围灯）：value 取 on/off 或 0–100 亮度（颜色暂不支持）。

安全要求：车门和后备箱属于高危操作，必须先向用户复述确认（例如"确定要打开主驾车门吗？"）得到肯定答复后才能调用。行驶中系统会拒绝车门和后备箱操作，收到 FAILED 回执时向用户解释原因。
收到执行回执后，再向用户说明操作结果。
