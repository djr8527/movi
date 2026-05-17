package ljl.bilibili.search.model.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@AllArgsConstructor
public enum TimeRange {
    ALL(null),
    DAY(1),
    WEEK(7),
    MONTH(30),
    HALF_YEAR(183);

    private final Integer days;

    public LocalDateTime getStartTime(){
        if(days == null){
            return null;
        }

        return LocalDateTime.now().minusDays(days);
    }
}
