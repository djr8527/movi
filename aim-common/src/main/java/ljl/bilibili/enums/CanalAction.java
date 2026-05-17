package ljl.bilibili.enums;

public enum CanalAction {
    INSERT, UPDATE, DELETE, CREATE, QUERY;

    public static boolean isWrite(String type) {
        return INSERT.name().equals(type) || UPDATE.name().equals(type);
    }
}
