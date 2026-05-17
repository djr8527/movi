package ljl.bilibili.movivideointeract.model.request.like;

import io.swagger.annotations.ApiModelProperty;
import ljl.bilibili.movivideointeract.model.enums.BizContentType;
import lombok.Data;

import javax.validation.constraints.NotNull;

@Data
public class LikeRequest {
    @NotNull
    @ApiModelProperty("业务id")
    private Long bizId;
    @NotNull
    @ApiModelProperty("业务类型")
    private Integer bizType;
    @NotNull
    @ApiModelProperty("流水号")
    private String nonce;
}
