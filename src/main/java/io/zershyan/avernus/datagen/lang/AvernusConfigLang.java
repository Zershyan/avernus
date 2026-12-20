package io.zershyan.avernus.datagen.lang;

import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.datagen.util.ConfigLangEntry;

import java.util.ArrayList;
import java.util.List;

public class AvernusConfigLang extends AvernusLang {
    private static final List<FinalEntry<String>> LABELS = new ArrayList<>();

    public static final ConfigLangEntry Realm = entry("realm", "Realm", "领域");
    public static final ConfigLangEntry Radius = entry("realm_radius", "Realm Radius", "领域半径");
    public static final ConfigLangEntry CloseCooldown = entry("close_cooldown_ticks", "Close Cooldown (ticks)", "关境冷却（tick）");
    public static final ConfigLangEntry AspectAttributes = entry("aspect_attributes", "Aspect Attributes", "境相属性");
    public static final ConfigLangEntry Umbral = entry("umbral", "Umbral", "幽冥境相");
    public static final ConfigLangEntry Infernal = entry("infernal", "Infernal", "炼狱境相");
    public static final ConfigLangEntry Silent = entry("silent", "Silent", "寂静境相");
    public static final ConfigLangEntry OwnerSpeedBonus = entry("owner_speed_bonus", "Owner Movement Speed Bonus", "开境者移速增幅");
    public static final ConfigLangEntry OwnerJumpBonus = entry("owner_jump_bonus", "Owner Jump Strength Bonus", "开境者跳跃强度增幅");
    public static final ConfigLangEntry OtherSpeedPenalty = entry("other_speed_penalty", "Other Movement Speed Reduction", "非开境者移速降幅");
    public static final ConfigLangEntry OwnerAttackBonus = entry("owner_attack_bonus", "Owner Attack Damage Bonus", "开境者攻击伤害增幅");
    public static final ConfigLangEntry OtherAttackPenalty = entry("other_attack_penalty", "Other Attack Damage Reduction", "非开境者攻击伤害降幅");
    public static final ConfigLangEntry OwnerArmorBonus = entry("owner_armor_bonus", "Owner Armor Bonus", "开境者护甲增幅");
    public static final ConfigLangEntry OwnerToughnessBonus = entry("owner_toughness_bonus", "Owner Armor Toughness Bonus", "开境者盔甲韧性增幅");
    public static final ConfigLangEntry OtherArmorPenalty = entry("other_armor_penalty", "Other Armor Reduction", "非开境者护甲降幅");
    public static final ConfigLangEntry OtherToughnessPenalty = entry("other_toughness_penalty", "Other Armor Toughness Reduction", "非开境者盔甲韧性降幅");
    public static final ConfigLangEntry Animation = entry("animation", "Animation", "演出");
    public static final ConfigLangEntry FlyDistance = entry("mirror_fly_distance", "Mirror Fly Distance", "镜子飞出距离");
    public static final ConfigLangEntry FlyTicks = entry("mirror_fly_ticks", "Mirror Fly Ticks", "镜子飞出时长");
    public static final ConfigLangEntry TurnTicks = entry("mirror_turn_ticks", "Mirror Settle Ticks", "镜子停稳时长");
    public static final ConfigLangEntry CrackTicks = entry("mirror_crack_ticks", "Mirror Crack Ticks", "镜子龟裂蓄势时长");
    public static final ConfigLangEntry Scatter = entry("shard_scatter_ticks", "Shard Scatter Ticks", "镜片飞射时长");
    public static final ConfigLangEntry Wave = entry("wave_ticks", "Wave Ticks", "波纹展开时长");
    public static final ConfigLangEntry Rebirth = entry("rebirth", "Rebirth", "往生");
    public static final ConfigLangEntry RegenerationTicks = entry("regeneration_ticks", "Regeneration Ticks", "生命恢复时长");
    public static final ConfigLangEntry RegenerationLevel = entry("regeneration_level", "Regeneration Level", "生命恢复等级");
    public static final ConfigLangEntry AbsorptionTicks = entry("absorption_ticks", "Absorption Ticks", "伤害吸收时长");
    public static final ConfigLangEntry AbsorptionLevel = entry("absorption_level", "Absorption Level", "伤害吸收等级");
    public static final ConfigLangEntry FireResistance = entry("fire_resistance_ticks", "Fire Resistance Ticks", "抗火时长");
    public static final ConfigLangEntry Visual = entry("visual", "Visual Effects", "视觉特效");
    public static final ConfigLangEntry EffectQuality = entry("effect_quality", "Effect Quality", "特效档位");
    public static final ConfigLangEntry QualityOff = entry("effect_quality.off", "Off", "关");
    public static final ConfigLangEntry QualityLow = entry("effect_quality.low", "Low", "低");
    public static final ConfigLangEntry QualityMedium = entry("effect_quality.medium", "Medium", "中");
    public static final ConfigLangEntry QualityHigh = entry("effect_quality.high", "High", "高");
    public static final ConfigLangEntry QualityUltra = entry("effect_quality.ultra", "Ultra", "极致");
    public static final ConfigLangEntry ScreenShake = entry("screen_shake", "Screen Shake", "镜头震动");
    public static final ConfigLangEntry ScreenFlash = entry("screen_flash", "Screen Flash", "闪屏");

    private static ConfigLangEntry entry(String path, String enUs, String zhCn) {
        var entry = new ConfigLangEntry(path);
        LABELS.add(new FinalEntry<>(entry.key(), new Lang(enUs, zhCn)));
        return entry;
    }

    private void configFile(String type, String enUs, String zhCn) {
        String key = new ConfigLangEntry("section." + Avernus.MODID + "." + type + ".toml").key();
        addFinalEntry(key, enUs, zhCn);
        addFinalEntry(key + ".title", "Avernus " + enUs, "厄渊" + zhCn);
    }

    private void tooltip(ConfigLangEntry option, String enUs, String zhCn) {
        addFinalEntry(option.key() + ".tooltip", enUs, zhCn);
    }

    private void section(ConfigLangEntry group, String enUs, String zhCn) {
        addFinalEntry(group.key() + ".button", "Edit", "编辑");
        tooltip(group, enUs, zhCn);
    }

    @Override
    protected void init() {
        entries.addAll(LABELS);
        addFinalEntry(new ConfigLangEntry("title").key(), "Avernus Configuration", "厄渊配置");
        configFile("client", "Client Settings", "客户端设置");
        configFile("server", "Server Settings", "服务端设置");

        section(Realm, "Set the size of the realm and the mirror cooldown.", "设置领域大小和镜子的冷却时间。");
        tooltip(Radius, "Horizontal radius of the realm in blocks.", "领域的水平半径，单位为格。");
        tooltip(CloseCooldown, "Ticks before the owner can open another realm. All mirrors share this cooldown.",
                "关闭领域后需等待多少刻才能再次开境。所有镜子共用此冷却。");

        section(AspectAttributes, "Each modifier applies independently. Set it to 0.2 for a 20 percent change or 0 to disable it. Changes apply to active realms.",
                "各项独立乘算。0.2 表示增减两成，0 表示禁用该项。改动对已开启的领域也生效。");
        section(Umbral, "Adjust movement speed and jump strength.", "调整移速和跳跃强度。");
        tooltip(OwnerSpeedBonus, "How much faster the owner moves in the realm.", "开境者在领域内的移速增幅。");
        tooltip(OwnerJumpBonus, "Increases takeoff speed, not jump height directly.", "提高起跳速度，不直接增加跳跃高度。");
        tooltip(OtherSpeedPenalty, "How much slower foes move in the realm.", "境内敌方的移速降幅。");
        section(Infernal, "Adjust attack damage.", "调整攻击伤害。");
        tooltip(OwnerAttackBonus, "Increases the owner's attack damage in the realm.", "提高开境者在领域内的攻击伤害。");
        tooltip(OtherAttackPenalty, "Reduces the attack damage of foes in the realm.", "降低境内敌方的攻击伤害。");
        section(Silent, "Adjust armor and armor toughness.", "调整护甲值和盔甲韧性。");
        tooltip(OwnerArmorBonus, "Increases the owner's armor in the realm.", "提高开境者在领域内的护甲值。");
        tooltip(OwnerToughnessBonus, "Increases the owner's armor toughness in the realm.", "提高开境者在领域内的盔甲韧性。");
        tooltip(OtherArmorPenalty, "Reduces the armor of foes in the realm.", "降低境内敌方的护甲值。");
        tooltip(OtherToughnessPenalty, "Reduces the armor toughness of foes in the realm.", "降低境内敌方的盔甲韧性。");

        section(Animation, "Adjust how the mirror moves and the realm unfolds.", "调整镜子运动和领域展开的过程。");
        tooltip(FlyDistance, "How far a standard mirror flies forward, in blocks.", "普通镜子向前飞出的距离，单位为格。");
        tooltip(FlyTicks, "Ticks the mirror takes to fly out or rise. It takes as long to return.", "镜子飞出或升起所需的刻数，返回时长相同。");
        tooltip(TurnTicks, "Ticks the mirror pauses before it starts to crack.", "镜子到位后、开始龟裂前停留的刻数。");
        tooltip(CrackTicks, "Ticks from the first crack to shattering. The cracks take as long to heal.", "从出现裂纹到碎裂所需的刻数，裂纹愈合时长相同。");
        tooltip(Scatter, "Ticks the shards travel before stopping. They retrace their paths as the realm closes.",
                "镜片从飞散到停下所需的刻数，收回时沿原路返回。");
        tooltip(Wave, "Ticks the ripple takes to reach the edge of the realm.", "波纹从中心扩展到领域边缘所需的刻数。");

        section(Rebirth, "Set the effects granted when the Rebirth Sigil saves the owner.", "设置往生境印救回开境者时给予的效果。");
        tooltip(RegenerationTicks, "Duration of Regeneration in ticks after Rebirth.", "往生触发后生命恢复效果持续的刻数。");
        tooltip(RegenerationLevel, "Level of Regeneration granted by Rebirth.", "往生触发后获得的生命恢复等级。");
        tooltip(AbsorptionTicks, "Duration of Absorption in ticks after Rebirth.", "往生触发后伤害吸收效果持续的刻数。");
        tooltip(AbsorptionLevel, "Level of Absorption granted by Rebirth.", "往生触发后获得的伤害吸收等级。");
        tooltip(FireResistance, "Duration of Fire Resistance in ticks after Rebirth.", "往生触发后抗火效果持续的刻数。");

        section(Visual, "Adjust realm effects, camera shake and flashes.", "调整领域特效、镜头震动和闪屏。");
        tooltip(EffectQuality, "Off keeps the basic realm tint and fog.", "关闭特效时仍保留领域的基础染色和雾。");
        tooltip(ScreenShake, "Shake the camera when the mirror shatters or the ripple passes.", "镜子碎裂或波纹经过时震动镜头。");
        tooltip(ScreenFlash, "Flash the screen when the mirror shatters or the ripple passes.", "镜子碎裂或波纹经过时让屏幕闪光。");
    }
}
