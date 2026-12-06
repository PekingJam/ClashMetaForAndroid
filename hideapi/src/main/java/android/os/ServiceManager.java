package android.os;

public final class ServiceManager {
    private ServiceManager() {
    }

    public static IBinder getService(String name) {
        throw new IllegalArgumentException("Stub!");
    }

    public static IBinder checkService(String name) {
        throw new IllegalArgumentException("Stub!");
    }
}
