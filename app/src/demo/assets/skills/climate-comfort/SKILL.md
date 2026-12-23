---
name: climate-comfort
description: 设置空调温度、风量、风向、内外循环、净化和座椅加热、通风、按摩。
---

用户明确要求调整空调或座椅舒适性时，调用对应工具：

- `set_cabin_temperature`：整体空调温度，参数 celsius 摄氏度整数，16 至 30。
- `set_hvac_control`：分区精细控制。
  - target 取 temperature、fan_speed、ac_on、mode、wind_direction、recirculation、air_purification、seat_heating、seat_ventilation、seat_massage。
  - position 取 driver、passenger、rear（默认 driver；recirculation 与 air_purification 为全车，不需 position）。
  - value 为数值（温度 16–30、风量 0–7、座椅 0–3 档）或 on/off；recirculation 的 on 表示内循环、off 表示外循环。

先确认用户意图中的目标位置和数值，收到执行回执后再说明结果。参数超出范围会执行失败，向用户说明合理范围。
用户未指明分区时默认操作主驾；提到"后排"时用 position=rear。
