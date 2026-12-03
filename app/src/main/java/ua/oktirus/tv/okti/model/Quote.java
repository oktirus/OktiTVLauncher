package ua.oktirus.tv.okti.model;

public class Quote {
    public final String id;
    public final String author;
    public final String text;

    public Quote(String id, String author, String text) {
        this.id = id;
        this.author = author;
        this.text = text;
    }

    public String getId() { return id; }
    public String getAuthor() { return author; }
    public String getText() { return text; }
}
