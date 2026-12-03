package ua.oktirus.tv.okti.model;

public class MusicTrack {
    public final String id;
    public final String title;
    public final String assetPath;

    public MusicTrack(String id, String title, String assetPath) {
        this.id = id;
        this.title = title;
        this.assetPath = assetPath;
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getAssetPath() { return assetPath; }
}
