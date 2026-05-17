package ljl.bilibili.search.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

@AllArgsConstructor
@Getter
public enum RankingPeriod {
    DAILY("daily","yyyyMMdd"),
    WEEKLY("weekly","yyyy'W'ww"),
    MONTHLY("monthly","yyyyMM"),
    YEARLY("yearly","yyyy"),
    ALL_TIME("alltime","");

    private final String keyPrefix;
    private final String dataPattern;

    public static RankingPeriod fromValue(String value){
        for (RankingPeriod period : values()) {
            if(period.keyPrefix.equalsIgnoreCase(value)){
                return period;
            }
        }

        throw new IllegalArgumentException("无效排行榜周期:"+value);
    }

}
