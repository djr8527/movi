package ljl.bilibili.video.model.enums;
import com.baomidou.mybatisplus.annotation.EnumValue;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum VideoCategoryEnum implements BaseEnum {
    // 1. 核心大类 (参考主流视频站)
    ANIME(1, "动画"),
    GAME(2, "游戏"),
    MUSIC(3, "音乐"),
    TECH(4, "科技"),     // 包含编程、数码
    KNOWLEDGE(5, "知识"), // 包含科普、教程
    LIFE(6, "生活"),      // 包含Vlog、美食、动物
    MOVIE(7, "影视"),     // 包含电影、剧集
    FASHION(8, "时尚"),

    // ... 中间预留位置给未来扩展 ...
    // 99. 兜底分类
    OTHER(99, "其他");

    @JsonValue
    @EnumValue
    private final Integer code;
    private final String desc;

    @JsonCreator
    public static VideoCategoryEnum of(Integer code) {
        for (VideoCategoryEnum e : values()) {
            if (e.code.equals(code)) {
                return e;
            }
        }
        return null;
    }
}
