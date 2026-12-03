package ua.oktirus.tv.okti.theme;

/** Theme-customizable UI labels with clean Ukrainian defaults. */
public final class ThemeStrings {
    public final String appTitle;
    public final String libraryTitle;
    public final String librarySubtitle;
    public final String scenesTitle;
    public final String scenesSubtitle;
    public final String effectsTitle;
    public final String effectsSubtitle;
    public final String settingsTitle;
    public final String orderTitle;
    public final String gameTitle;
    public final String archiveLabel;
    public final String storePromoHint;
    public final String brandSubtitle;
    public final String dockTitle;
    public final String archiveSubtitle;
    public final String footerSignature;

    public ThemeStrings(String appTitle, String libraryTitle, String librarySubtitle,
                        String scenesTitle, String scenesSubtitle,
                        String effectsTitle, String effectsSubtitle,
                        String settingsTitle, String orderTitle,
                        String gameTitle, String archiveLabel, String storePromoHint,
                        String brandSubtitle, String dockTitle,
                        String archiveSubtitle, String footerSignature) {
        this.appTitle = appTitle;
        this.libraryTitle = libraryTitle;
        this.librarySubtitle = librarySubtitle;
        this.scenesTitle = scenesTitle;
        this.scenesSubtitle = scenesSubtitle;
        this.effectsTitle = effectsTitle;
        this.effectsSubtitle = effectsSubtitle;
        this.settingsTitle = settingsTitle;
        this.orderTitle = orderTitle;
        this.gameTitle = gameTitle;
        this.archiveLabel = archiveLabel;
        this.storePromoHint = storePromoHint;
        this.brandSubtitle = brandSubtitle;
        this.dockTitle = dockTitle;
        this.archiveSubtitle = archiveSubtitle;
        this.footerSignature = footerSignature;
    }

    public static ThemeStrings defaults() {
        return new ThemeStrings(
                "Okti TV",
                "Усі застосунки",
                "Оберіть застосунок або закріпіть його на головному екрані",
                "Сцени",
                "Оберіть атмосферу головного екрана",
                "Ефекти фокусу",
                "Оберіть стиль підсвічування активної картки",
                "Налаштування",
                "Порядок обраного",
                "Мінігра",
                "Усі застосунки",
                "У Налаштуваннях доступний Магазин тем.",
                "КОЛЕКЦІЯ СВІТІВ",
                "Улюблені застосунки",
                "Повний каталог",
                "Okti TV · Світи"
        );
    }
}
