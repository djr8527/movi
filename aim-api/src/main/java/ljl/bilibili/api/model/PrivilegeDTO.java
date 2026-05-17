package ljl.bilibili.api.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class PrivilegeDTO {
    private Integer collectGroup;
    private Integer remotelyLike;
    private Integer fansList;
    private Integer idolList;
    private Integer videoSubmission;
}
