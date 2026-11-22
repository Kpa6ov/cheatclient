package com.he.cheatclient.module.render;

import com.he.cheatclient.module.Category;
import com.he.cheatclient.module.Module;
import com.he.cheatclient.setting.BoolSetting;
import com.he.cheatclient.setting.ColorSetting;

public class HUD extends Module {
    public final BoolSetting watermark = add(new BoolSetting("Watermark", true));
    public final BoolSetting arrayList = add(new BoolSetting("ArrayList", true));
    public final ColorSetting color = add(new ColorSetting("Color", 0xFF6BD98A));

    public HUD() {
        super("HUD", "Watermark and enabled module list", Category.RENDER);
    }
}
