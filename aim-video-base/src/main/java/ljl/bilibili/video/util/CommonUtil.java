package ljl.bilibili.video.util;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;

/**
 * <p>
 * 功能：通用工具类
 * </p>
 *
 * @author 陈伟伟
 * @version 1.0
 * @since 2025/1/5 下午7:00
 */
@Slf4j
public class CommonUtil {


    /**
     * 根据文件名称获取文件后缀
     */
    public static String getFileSuffix(String fileName) {
        if (StrUtil.isBlank(fileName)) {
            throw new IllegalArgumentException("文件名不能为空");
        }
        int dotIndex = fileName.lastIndexOf(".");
        if (dotIndex < 0 || dotIndex == fileName.length() - 1) {
            throw new IllegalArgumentException("文件名缺少有效后缀: " + fileName);
        }
        String suffix = fileName.substring(dotIndex + 1);
        if (suffix.contains("/") || suffix.contains("\\") || suffix.contains("..")) {
            throw new IllegalArgumentException("文件后缀包含非法字符: " + suffix);
        }
        return suffix;
    }


    /**
     * 根据文件后缀，生成文件存储：年/月/日/uuid.suffix 格式
     */
    public static String getFilePath(String fileName) {
        String suffix = getFileSuffix(fileName);
        // 生成文件在存储桶中的唯一键
        return StrUtil.format("{}/{}/{}/{}.{}", DateUtil.thisYear(), DateUtil.thisMonth() + 1,DateUtil.thisDayOfMonth(), IdUtil.randomUUID(), suffix);
    }

    /**
     * 根据文件后缀，生成文件存储：年/月/日/fileMd5.suffix 格式
     */
    public static String getFilePath(String fileMd5,String fileName) {
        String suffix = getFileSuffix(fileName);
        // 生成文件在存储桶中的唯一键
        return StrUtil.format("{}/{}/{}/{}.{}", DateUtil.thisYear(), DateUtil.thisMonth() + 1,DateUtil.thisDayOfMonth(), fileMd5, suffix);
    }
}