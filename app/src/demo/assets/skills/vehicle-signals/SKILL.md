---
name: vehicle-signals
description: 读取车机信号与车况状态。
---

读取车辆当前信号时调用 `read_vehicle_signals`。
参数 keys 为逗号分隔的信号 key；留空返回全部可读信号。只使用下列 key，不要编造：

| key | 含义 | 单位 |
| --- | --- | --- |
| vehicle_speed | 车速 | km/h |
| vehicle_gear | 挡位(0驻车/1倒挡/2空挡/3前进) |  |
| drive_style | 驾驶模式(0经济/1舒适/2运动) |  |
| total_odometer_km | 总里程 | km |
| charging_plugged | 充电枪连接 |  |
| soc_percent | 动力电池电量 | % |
| ev_range_km | 纯电续航 | km |
| total_range_km | 综合续航 | km |
| avg_elec_consumption | 平均电耗 | kWh/100km |
| avg_fuel_consumption | 平均油耗 | L/100km |
| door_pos_front_left | 主驾车门 |  |
| door_pos_front_right | 副驾车门 |  |
| door_pos_rear_left | 左后车门 |  |
| door_pos_rear_right | 右后车门 |  |
| trunk_pos | 后备箱盖 |  |
| passenger_occupied | 副驾有人 |  |
| tire_pressure_front_left | 左前胎压 | bar |
| tire_pressure_front_right | 右前胎压 | bar |
| tire_pressure_rear_left | 左后胎压 | bar |
| tire_pressure_rear_right | 右后胎压 | bar |
| cabin_temperature_c | 车内温度 | °C |
| outside_temperature | 车外温度 | °C |
| hvac_setpoint_c | 空调设定温度(双区共享) | °C |
| hvac_temperature_driver | 主驾空调温度 | °C |
| hvac_temperature_passenger | 副驾空调温度 | °C |
| hvac_fan_speed | 主驾空调风量 | 档 |
| hvac_ac_on | 空调开关 |  |
| hvac_mode | 空调模式(0吹脸/1吹脚/2混合/3除霜) |  |
| hvac_wind_direction | 主驾空调风向(位掩码) |  |
| driver_heating | 主驾座椅加热 | 档 |
| passenger_heating | 副驾座椅加热 | 档 |
| seat_ventilation_driver | 主驾座椅通风 | 档 |
| seat_ventilation_passenger | 副驾座椅通风 | 档 |
| head_light_switch | 大灯开关 |  |
| headlights_on | 大灯点亮状态 |  |
| rear_fog_lamp_switch | 后雾灯开关 |  |
| hvac_ac_on_rear | 后排空调开关 |  |
| hvac_temperature_rear | 后排空调温度 | °C |
| hvac_fan_speed_passenger | 副驾空调风量 | 档 |
| hvac_fan_speed_rear | 后排空调风量 | 档 |
| hvac_wind_direction_passenger | 副驾空调风向(位掩码) |  |
| hvac_wind_direction_rear | 后排空调风向(位掩码) |  |
| hvac_recirculation | 空调内循环 |  |
| air_purification_on | 空气净化 |  |
| seat_massage_driver | 主驾座椅按摩 | 档 |
| seat_massage_passenger | 副驾座椅按摩 | 档 |
| window_pos_front_left | 主驾车窗开度 | % |
| window_pos_front_right | 副驾车窗开度 | % |
| window_pos_rear_left | 左后车窗开度 | % |
| window_pos_rear_right | 右后车窗开度 | % |
| sunroof_pos | 天窗开度 | % |
| sunshade_pos | 遮阳帘开度 | % |
| child_lock_rear_left | 后排左儿童锁 |  |
| child_lock_rear_right | 后排右儿童锁 |  |
| ambient_light_brightness | 氛围灯亮度 | % |
| cabin_air_quality | 车内空气质量(1优/2良/3中/4差) | 级 |
| outside_air_quality | 车外空气质量(1优/2良/3中/4差) | 级 |
| cabin_humidity | 车内湿度 | % |
| cabin_pm25 | 车内PM2.5 | μg/m³ |
| rear_cabin_temperature | 后排车内温度 | °C |

回答用户车况问题时先读取信号，用返回值作答，不要凭空猜测数值。结果中 unknown 列表里的 key 表示当前不可用。
车内湿度、PM2.5、空气质量等信号可用于主动建议（如空气差时建议开净化或内循环）。
