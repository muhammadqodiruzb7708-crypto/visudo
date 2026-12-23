package dev.visudo.client.modules;

import dev.visudo.menu.HudCard;
import java.util.List;

/** A module that shows one card on the game screen. The HUD draws it; an empty list means no card. */
public interface CardModule {
    String corner();

    String title();

    List<HudCard.Row> rows();
}
