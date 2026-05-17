package ljl.bilibili.search.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor
@Getter
public enum UserSortType {
    RELEVANCE("_score","相关度"),
    FANS_DESC("fansCount","粉丝数从高到低"),
    FANS_ASC("fansCount","粉丝数从低到高");

    private final String field;
    private final String desc;
}
