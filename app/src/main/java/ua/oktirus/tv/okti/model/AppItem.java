package ua.oktirus.tv.okti.model;

import android.graphics.drawable.Drawable;

public class AppItem {
    public final String packageName;
    public final String activityName;
    public final String name;
    public final String kind;
    public final String description;
    public final Drawable iconDrawable;
    public boolean isPinned;

    public AppItem(String packageName, String name, String kind, String description, Drawable iconDrawable) {
        this(packageName, null, name, kind, description, iconDrawable);
    }

    public AppItem(String packageName, String activityName, String name, String kind, String description, Drawable iconDrawable) {
        this.packageName = packageName;
        this.activityName = activityName;
        this.name = name;
        this.kind = kind;
        this.description = description;
        this.iconDrawable = iconDrawable;
        this.isPinned = false;
    }

    public String getPackageName() { return packageName; }
    public String getActivityName() { return activityName; }
    public String getName() { return name; }
    public String getKind() { return kind; }
    public String getDescription() { return description; }
    public Drawable getIconDrawable() { return iconDrawable; }
    public boolean isPinned() { return isPinned; }
    public void setPinned(boolean pinned) { this.isPinned = pinned; }
}
