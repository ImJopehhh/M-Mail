package net.mappleproject.mmail.ui.java;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class JavaReadDialogTest {

    @Test
    void shouldUseSixMessagesPerPage() {
        assertEquals(6, JavaReadDialog.MESSAGES_PER_PAGE);
    }

    @Test
    void shouldIsolateCounterAndDisabledOlderFromNewerUnderlineAndClickEvent() {
        Component activeNewer = JavaDialogFactory.MM.deserialize("<gold><b><u>« Newer</u></b></gold>")
                .clickEvent(ClickEvent.runCommand("/mmail_dummy_prev"));
        Component disabledOlder = JavaDialogFactory.MM.deserialize("<dark_gray><b><!underlined>Older »</!underlined></b></dark_gray>");

        Component bar = JavaReadDialog.buildPageSwitcher(3, 4, activeNewer, disabledOlder);
        assertEquals(3, bar.children().size());

        Component counterChild = bar.children().get(1);
        assertEquals(TextDecoration.State.FALSE, counterChild.decoration(TextDecoration.UNDERLINED));
        assertEquals(TextDecoration.State.FALSE, counterChild.decoration(TextDecoration.BOLD));
        assertNull(counterChild.clickEvent());

        Component olderChild = bar.children().get(2);
        assertEquals(TextDecoration.State.TRUE, olderChild.decoration(TextDecoration.BOLD));
        assertEquals(TextDecoration.State.FALSE, olderChild.decoration(TextDecoration.UNDERLINED));
        assertNull(olderChild.clickEvent());
    }
}
