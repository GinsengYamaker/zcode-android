package com.zcode.mobile;

/** Локальная запись привязанного компьютера. */
public final class PairedDevice {
    /** Необратимый локальный ID, а не исходный sid. */
    public final String id;
    /** Полный официальный remote URL; хранится только в зашифрованном виде. */
    public final String url;
    public final String name;
    public final String mid;
    public final long boundAt;

    public PairedDevice(String id, String url, String name, long boundAt) {
        this(id, url, name, boundAt, PairUrl.extractDeviceMid(url));
    }

    public PairedDevice(String id, String url, String name, long boundAt, String mid) {
        this.id = id;
        this.url = url;
        this.name = name;
        this.mid = mid;
        this.boundAt = boundAt;
    }
}
