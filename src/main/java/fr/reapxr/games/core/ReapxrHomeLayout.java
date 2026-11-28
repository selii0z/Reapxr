package fr.reapxr.games.core;

import java.util.List;
import java.util.Optional;
import static fr.reapxr.games.core.MilitaryGamesHome.Rect;

/** Logical GUI layout for the independent REAPXR home. No Minecraft or server dependencies. */
public final class ReapxrHomeLayout {
    private ReapxrHomeLayout() {}
    public enum Tab {
        MULTI("Multi"), REWARDS("Récompenses"), PRESTIGE("Prestige"), GROUP("Groupe"), QUESTS("Quêtes"), SETTINGS("Paramètres");
        public final String label;
        Tab(String label) { this.label = label; }
    }
    public record Layout(Rect frame, Rect header, Rect navigation, Rect operator, Rect prestige,
                         Rect modes, Rect preview, List<Rect> tabs, List<Rect> cards, Rect launch) {
        public Layout { tabs = List.copyOf(tabs); cards = List.copyOf(cards); }
    }
    public static Optional<Layout> fit(int width, int height) {
        if (width < 420 || height < 240) return Optional.empty();
        int w = Math.min(width - 16, 1100), h = Math.min(height - 16, w * 54 / 100);
        if (h < 210) return Optional.empty();
        int x = (width - w) / 2, y = (height - h) / 2;
        int gap = 4, head = Math.max(34, h * 18 / 100), bodyY = y + head + gap, bodyH = h - head - 2 * gap;
        int navW = Math.max(88, w * 11 / 100), profileW = w * 17 / 100, previewW = w * 23 / 100;
        int navX = x + gap, profileX = navX + navW + gap, modesX = profileX + profileW + gap;
        int previewX = x + w - gap - previewW, modesW = previewX - gap - modesX;
        Rect nav = new Rect(navX, bodyY, navW, bodyH), modes = new Rect(modesX, bodyY, modesW, bodyH);
        Rect preview = new Rect(previewX, bodyY, previewW, bodyH);
        int operatorH = (bodyH - gap) * 55 / 100;
        Rect operator = new Rect(profileX, bodyY, profileW, operatorH);
        Rect prestige = new Rect(profileX, bodyY + operatorH + gap, profileW, bodyH - operatorH - gap);
        int tabH = Math.min(24, (bodyH - 7 * gap) / 6);
        var tabs = new java.util.ArrayList<Rect>();
        for (int i=0;i<6;i++) tabs.add(new Rect(navX+gap,bodyY+gap+i*(tabH+gap),navW-2*gap,tabH));
        int cardW = (modesW-3*gap)/2, cardH = (bodyH-18-3*gap)/2;
        var cards = new java.util.ArrayList<Rect>();
        for (int i=0;i<4;i++) cards.add(new Rect(modesX+gap+(i%2)*(cardW+gap),bodyY+18+gap+(i/2)*(cardH+gap),cardW,cardH));
        Rect launch = new Rect(previewX+gap,bodyY+bodyH-24,previewW-2*gap,20);
        return Optional.of(new Layout(new Rect(x,y,w,h),new Rect(x+gap,y+gap,w-2*gap,head-gap),nav,operator,prestige,modes,preview,tabs,cards,launch));
    }
}
