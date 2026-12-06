package de.robv.android.xposed;

public class XSharedPreferences {
    public XSharedPreferences(String packageName, String prefFileName) {}
    public synchronized void reload() {}
    public synchronized boolean hasFileChanged() { return false; }
    public boolean contains(String key) { return false; }
    public boolean getBoolean(String key, boolean defValue) { return defValue; }
    public float getFloat(String key, float defValue) { return defValue; }
    public int getInt(String key, int defValue) { return defValue; }
    public String getString(String key, String defValue) { return defValue; }
}
