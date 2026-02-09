package ljl.bilibili.movicommonmq.util;

public class RocketMQContext {
    public static final ThreadLocal<Integer> RETRY_TIMES = new ThreadLocal<>();

    public static void setRetryTimes(int retryTimes){
        RETRY_TIMES.set(retryTimes);
    }

    public static int getRetryTimes(){
        return RETRY_TIMES.get()!=null?RETRY_TIMES.get():0;
    }

    public static void clear(){
        RETRY_TIMES.remove();
    }
}
