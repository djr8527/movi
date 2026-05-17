package ljl.bilibili.model.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
public class CanalBean<T> {
    private String type;         // UPDATE, INSERT, DELETE
    private String table;        // t_video_info
    private String database;     // bilibili
    private List<T> data;        // 变更后的新数据
    private List<Map<String, Object>> old; // 变更前的旧数据
    private Long ts;             // 毫秒时间戳
    private List<String> pkNames; // 主键字段名
}
