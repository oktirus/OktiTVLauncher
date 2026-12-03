package ua.oktirus.tv.okti.model;

public class Technique {
    public final String id;
    public final String name;
    public final String subtitle;
    public final int accentColor;
    public final String mode;
    public final String description;

    public Technique(String id, String name, String subtitle, int accentColor, String mode, String description) {
        this.id = id;
        this.name = name;
        this.subtitle = subtitle;
        this.accentColor = accentColor;
        this.mode = mode;
        this.description = description;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getSubtitle() { return subtitle; }
    public int getAccentColor() { return accentColor; }
    public String getMode() { return mode; }
    public String getDescription() { return description; }
}
