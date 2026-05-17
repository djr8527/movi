package ljl.bilibili.search.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum CategoryEnum {

    ANIME(1, "动画"),
    GAME(2, "游戏"),
    MUSIC(3, "音乐"),
    TECH(4, "科技"),
    KNOWLEDGE(5, "知识"),
    LIFE(6, "生活"),
    MOVIE(7, "影视"),
    FASHION(8, "时尚"),
    OTHER(99, "其他");

    private final int code;
    private final String desc;

    public static CategoryEnum fromCode(int code) {
        for (CategoryEnum c : values()) {
            if (c.code == code) {
                return c;
            }
        }
        return OTHER;
    }
}
