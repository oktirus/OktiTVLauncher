package ua.oktirus.tv.okti.model;

public class Scene {
    public final String id;
    public final String title;
    public final String subtitle;
    public final String badge;
    public final String accentHex;
    public final boolean darkText;
    public final String heroTitle;
    public final String heroDesc;
    public final String imageAsset;
    public final String thumbAsset;
    public final String particles;
    public final int[] palette;

    public Scene(String id, String title, String subtitle, String badge, String accentHex,
                 boolean darkText, String heroTitle, String heroDesc, String imageAsset,
                 String thumbAsset, String particles, int[] palette) {
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
        this.badge = badge;
        this.accentHex = accentHex;
        this.darkText = darkText;
        this.heroTitle = heroTitle;
        this.heroDesc = heroDesc;
        this.imageAsset = imageAsset;
        this.thumbAsset = thumbAsset;
        this.particles = particles;
        this.palette = palette;
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getSubtitle() { return subtitle; }
    public String getBadge() { return badge; }
    public String getAccentHex() { return accentHex; }
    public boolean isDarkText() { return darkText; }
    public String getHeroTitle() { return heroTitle; }
    public String getHeroDesc() { return heroDesc; }
    public String getImageAsset() { return imageAsset; }
    public String getThumbAsset() { return thumbAsset; }
    public String getParticles() { return particles; }
    public int[] getPalette() { return palette; }
}
