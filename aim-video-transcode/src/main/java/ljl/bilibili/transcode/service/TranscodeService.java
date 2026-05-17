package ljl.bilibili.transcode.service;

import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.model.dto.TranscodeDTO;
import ljl.bilibili.transcode.entity.TranscodeTask;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 视频转码服务接口，负责转码任务的生命周期管理、执行和结果通知。
 */
@Service
public interface TranscodeService {

    /**
     * 获取或创建转码任务。
     * <p>
     * 根据 fileMd5 查询已有任务记录：
     * <ul>
     *   <li>不存在 → 新建任务并插入数据库（通过唯一索引防并发重复）</li>
     *   <li>已存在且 SUCCESS → 幂等跳过，返回 null</li>
     *   <li>已存在且处理中 → 根据 ACTIVE_TIME 阈值判断是否活跃，活跃则避让返回 null，否则视为僵尸任务重置状态</li>
     *   <li>已存在且 FAIL → 重置状态，允许重新处理</li>
     * </ul>
     *
     * @param fileMd5        文件 MD5，作为任务唯一标识
     * @param objectVideoSrc MinIO 中源视频的 objectKey
     * @param fileSize       文件大小（字节）
     * @param isAsync        true 表示大文件异步转码（初始状态 WAITING_BIGFILE），false 表示小文件同步转码（初始状态 PROCESSING）
     * @return 可执行的 TranscodeTask，若应跳过则返回 null
     */
    TranscodeTask getOrCreateTranscodeTask(String fileMd5, String objectVideoSrc, Long fileSize, boolean isAsync);

    /**
     * 执行完整的转码流程。
     * <p>
     * 依次完成：下载源文件 → 截取封面并上传 → FFmpeg HLS 转码 → 上传切片（含完整性校验）→ 更新任务状态为 SUCCESS 并发送 MQ 回调。
     * 转码失败时抛出异常，由调用方决定重试策略。临时文件在 finally 中清理。
     *
     * @param taskEntity 待转码的任务实体（需包含 fileMd5、objectSource 等字段）
     * @return true 表示转码成功
     * @throws RuntimeException 转码过程中任何环节失败
     */
    boolean executeTranscode(TranscodeTask taskEntity);

    /**
     * 发送转码结果 MQ 消息（回调通知 video-base）。
     * <p>
     * 自动感知事务上下文：若当前在事务中，注册 afterCommit 钩子延迟发送；否则立即发送。
     * 确保数据库状态与 MQ 消息的一致性。
     *
     * @param dto     转码结果 DTO，包含 fileMd5、status、objectKeyTarget 等
     * @param fileMd5 文件 MD5，用作 MQ 消息的 key
     */
    void sendTranscodeResult(TranscodeDTO dto, String fileMd5);

    /**
     * 在事务内更新转码任务数据库状态并发送结果回调。
     * <p>
     * 将 updateTask 写入数据库，并通过 {@link #sendTranscodeResult} 在事务提交后发送 MQ 消息，
     * 保证数据库更新与 MQ 发送的原子性。
     *
     * @param updateTask 需要更新的任务实体（需设置 id、status、objectTarget 等字段）
     * @param dto        转码结果 DTO
     * @param fileMd5    文件 MD5
     */
    void updateDbStatus(TranscodeTask updateTask, TranscodeDTO dto, String fileMd5);

    /**
     * 按状态分片查询转码任务列表。
     * <p>
     * 使用 MOD(id, shardTotal) = shardIndex 进行分片，支持多实例并行拉取任务，按创建时间升序排列。
     *
     * @param status     目标任务状态
     * @param taskNum    单次拉取的最大任务数
     * @param shardTotal 分片总数（通常等于执行器实例数）
     * @param shardIndex 当前分片索引
     * @return 符合条件的任务列表
     */
    List<TranscodeTask> getTranscodeTasksByStatus(TranscodeStatus status, Integer taskNum, Integer shardTotal, Integer shardIndex);

    /**
     * 通过 MQ 通知 video-base 转码状态变更（非结果回调，仅状态同步）。
     * <p>
     * 用于转码开始前通知 video-base 将 file_meta 状态更新为 PROCESSING 等中间态。
     * 发送失败仅打印 warn 日志，不阻断转码流程。
     *
     * @param fileMd5 文件 MD5
     * @param status  要通知的状态
     */
    void updateTranscodeStatus(String fileMd5, TranscodeStatus status);

    /**
     * 批量更新转码任务状态，同时刷新 updateTime。
     * <p>
     * 在事务内逐条更新，确保 updateTime 同步刷新，避免刚变更状态的任务被僵尸清理误判。
     * 典型场景：TranscodeAsyncJob 将 WAITING_BIGFILE 批量切换为 PROCESSING_BIGFILE。
     *
     * @param tasks  待更新的任务列表
     * @param status 目标状态
     */
    void updateStatus(List<TranscodeTask> tasks, TranscodeStatus status);

    /**
     * 更新单个任务的状态和重试次数，同时刷新 updateTime。
     * <p>
     * 用于 MQ 消费失败时记录重试计数，便于监控和排查。
     *
     * @param task       待更新的任务实体
     * @param status     目标状态
     * @param retryCount 当前重试次数
     */
    void updateStatusWithRetryCount(TranscodeTask task, TranscodeStatus status, int retryCount);

    /**
     * 重置僵尸任务（补偿 Job 调用）。
     * <p>
     * 分两类处理：
     * <ul>
     *   <li>大文件：PROCESSING_BIGFILE 超过 {@code ZOMBIE_DEADLINE_BIG_FILE_HOURS} 小时 → 回滚为 WAITING_BIGFILE，等待下次调度重新拉取</li>
     *   <li>小文件：PROCESSING 超过 {@code ZOMBIE_DEADLINE_SMALL_FILE_MINUTES} 分钟 → 标记 FAIL 并发送失败回调通知 video-base</li>
     * </ul>
     *
     * @return 本次重置的僵尸任务总数
     */
    int resetDeadTask();
}
