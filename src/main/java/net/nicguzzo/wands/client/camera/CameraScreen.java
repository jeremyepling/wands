//?if = 26.1.2 {
package net.nicguzzo.wands.client.camera;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.nicguzzo.wands.client.gui.Divider;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

import static net.nicguzzo.wands.client.camera.ArchitectsCamera.*;
import static net.nicguzzo.wands.client.camera.CameraBook.*;
import static net.nicguzzo.wands.client.camera.CameraOverlay.*;

final class CameraScreen extends Screen {
    private int x;
    private int y;
    private int index;
    private EditBox name;
    private final Divider divider = new Divider(244);

    CameraScreen() {
        super(Component.literal("Architect’s Camera"));
        index = Math.max(0, dimensionViews().indexOf(selected));
    }

    @Override
    protected void init() {
        x = (width - 260) / 2;
        y = (height - 184) / 2;
        divider.x = x + 8;
        divider.y = y + 109;
        List<View> views = dimensionViews();
        index = Math.clamp(index, 0, Math.max(0, views.size() - 1));
        View view = displayed();

        button("‹", 8, 24, 20, () -> browse(-1)).active = views.size() > 1;
        button("›", 232, 24, 20, () -> browse(1)).active = views.size() > 1;
        name = new EditBox(font, x + 34, y + 24, 148, 18, Component.literal("Camera name"));
        name.setMaxLength(32);
        if (view != null) name.setValue(view.name());
        name.setEditable(view != null);
        addRenderableWidget(name);
        button("Rename", 186, 24, 42, this::rename).active = view != null;

        boolean viewing = view != null && selected != null && view.id().equals(selected.id());
        boolean plate = viewing && view.plate() != null;
        button("View", 132, 49, 57, () -> switchTo(false)).active = view != null && available(view.pose().position());
        button("Recolor", 194, 49, 58, this::recolor).active = view != null;
        button("Fly", 132, 70, 57, () -> switchTo(true)).active = active();
        button("Update", 194, 70, 58, () -> { updateView(); done(); }).active = viewing && comparison == Comparison.LIVE;
        button("Lens · " + lens.label, 132, 91, 120, () -> { changeLens(); rebuildWidgets(); }).active = active();

        button("Live", 8, 116, 54, () -> show(Comparison.LIVE)).active = viewing;
        button("Plate", 66, 116, 58, () -> show(Comparison.PLATE)).active = plate;
        button("Split", 128, 116, 58, () -> show(Comparison.SPLIT)).active = plate;
        button(view != null && view.plate() != null ? "Replace" : "Capture", 190, 116, 62, () -> {
            if (flying || comparison != Comparison.LIVE) open(displayed());
            capture();
            done();
        }).active = viewing;

        button("Clear plate", 8, 137, 70, () -> { removePlate(); rebuildWidgets(); }).active = plate;
        button("Remove", 82, 137, 56, () -> { remove(displayed()); rebuildWidgets(); }).active = view != null;
        button("Cameras · " + switch (book.visibility) {
            case TOOLS -> "With tools";
            case ALWAYS -> "Always";
            case HIDDEN -> "Hidden";
        }, 142, 137, 110, this::visibility);

        button("Transition · " + book.transitionMillis + " ms", 8, 158, 118, this::transition);
        button("Done", 190, 158, 62, this::done);
    }

    private Button button(String text, int dx, int dy, int width, Runnable action) {
        return addRenderableWidget(Button.builder(Component.literal(text), b -> action.run())
                .bounds(x + dx, y + dy, width, 18).build());
    }

    private View displayed() {
        var views = dimensionViews();
        return views.isEmpty() ? null : views.get(index);
    }

    private void browse(int direction) {
        index = Math.floorMod(index + direction, dimensionViews().size());
        rebuildWidgets();
    }

    private void rename() {
        View view = displayed();
        String value = name.getValue().strip();
        if (!value.isBlank()) replace(new View(view.id(), view.dimension(), value, view.color(),
                view.mount(), view.pose(), view.lens(), view.plate()));
        rebuildWidgets();
    }

    private void recolor() {
        View view = displayed();
        replace(new View(view.id(), view.dimension(), view.name(), (view.color() + 1) % COLORS.length,
                view.mount(), view.pose(), view.lens(), view.plate()));
        rebuildWidgets();
    }

    private void switchTo(boolean flight) {
        View view = displayed();
        if (view != null && (selected == null || !selected.id().equals(view.id()) || !flight)) open(view);
        if (flight) resume();
        done();
    }

    private void show(Comparison mode) {
        compare(mode);
        done();
    }

    private void visibility() {
        Visibility old = book.visibility;
        book.visibility = Visibility.values()[(old.ordinal() + 1) % Visibility.values().length];
        if (!save()) book.visibility = old;
        rebuildWidgets();
    }

    private void transition() {
        int old = book.transitionMillis;
        book.transitionMillis = switch (old) {
            case 0 -> 80;
            case 80 -> 140;
            case 140 -> 220;
            default -> 0;
        };
        if (!save()) book.transitionMillis = old;
        rebuildWidgets();
    }

    private void done() {
        game().setScreen(null);
    }

    @Override
    public void onClose() {
        leave();
        done();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta) {}

    @Override
    public void extractRenderState(GuiGraphicsExtractor gui, int mouseX, int mouseY, float delta) {
        gui.fill(x, y, x + 260, y + 184, WALNUT);
        gui.fill(x + 3, y + 3, x + 257, y + 4, BRASS);
        divider.render(gui, font, mouseX, mouseY);
        gui.text(font, title, x + 8, y + 10, PAPER, false);
        View view = displayed();
        gui.fill(x + 8, y + 49, x + 127, y + 99, 0xffa78457);
        gui.fill(x + 10, y + 51, x + 125, y + 97, 0xff241a16);
        if (view == null) {
            gui.text(font, "Use in flight to save", x + 16, y + 69, PAPER, false);
        } else {
            if (!CameraPlates.thumbnail(gui, view.plate(), x + 10, y + 51, 115, 46))
                gui.text(font, "No plate exposed", x + 18, y + 70, PAPER, false);
            gui.fill(x + 9, y + 102, x + 15, y + 109, 0xff000000 | COLORS[view.color()]);
            double dist = game().player.getEyePosition().distanceTo(view.pose().position());
            gui.text(font, String.format(Locale.ROOT, "%.1f m · Y %.1f", dist, view.pose().y()),
                    x + 20, y + 101, PAPER, false);
        }
        super.extractRenderState(gui, mouseX, mouseY, delta);
    }
}
//?}
