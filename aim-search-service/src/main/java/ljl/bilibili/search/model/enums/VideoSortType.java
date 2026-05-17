package ljl.bilibili.search.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum VideoSortType {
    HOTTEST("hotScore","热门"),
    NEWEST("publishTime","最新");

    private final String field;
    private final String desc;
}
