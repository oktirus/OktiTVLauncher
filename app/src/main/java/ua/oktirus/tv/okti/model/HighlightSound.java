package ua.oktirus.tv.okti.model;

public class HighlightSound {
    public final String id;
    public final String title;
    public final String cueAsset;

    public HighlightSound(String id, String title, String cueAsset) {
        this.id = id;
        this.title = title;
        this.cueAsset = cueAsset;
    }

    public String getId() { return id; }
    public String getTitle() { return title; }
    public String getCueAsset() { return cueAsset; }
}
