package ljl.bilibili.context;

public class UserContext {
    public static final ThreadLocal<Long> USER_ID = new ThreadLocal<>();
    public static final ThreadLocal<String> USER_ROLE = new ThreadLocal<>();

    public static void setUserId(Long userId){
        USER_ID.set(userId);
    }

    public static void setUserRole(String userRole){
        USER_ROLE.set(userRole);
    }

    public static Long getUserId(){
        return USER_ID.get();
    }

    public static String getUserRole(){
        return USER_ROLE.get();
    }

    public static void remove(){
        USER_ID.remove();;
        USER_ROLE.remove();
    }
}
