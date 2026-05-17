package ljl.bilibili.enums;

// 所有错误码枚举都要实现这个接口
public interface IResultCode {
    // 错误码命名规范
    // A BB CC
    //A (1位): 错误级别
        // 1: 系统级/通用 (Common)
        // 2: 业务级
    //BB (2位): 服务模块编号 (服务ID)
        // 00: 通用
        // 01: 用户服务
        // 02: 视频服务
        // 03: 互动服务(点赞/收藏)
    //CC (2位): 具体自增错误ID
    Integer getCode();
    String getMsg();
}
