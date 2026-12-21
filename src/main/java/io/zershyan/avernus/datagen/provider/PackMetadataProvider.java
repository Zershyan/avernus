package io.zershyan.avernus.datagen.provider;

import io.zershyan.avernus.datagen.lang.AvernusKeyLang;
import net.minecraft.DetectedVersion;
import net.minecraft.data.PackOutput;
import net.minecraft.data.metadata.PackMetadataGenerator;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.util.InclusiveRange;

import java.util.Optional;

public class PackMetadataProvider extends PackMetadataGenerator {
    public PackMetadataProvider(PackOutput output) {
        super(output);
        int resources = DetectedVersion.BUILT_IN.getPackVersion(PackType.CLIENT_RESOURCES);
        int data = DetectedVersion.BUILT_IN.getPackVersion(PackType.SERVER_DATA);
        add(PackMetadataSection.TYPE, new PackMetadataSection(AvernusKeyLang.Resource, resources,
                Optional.of(new InclusiveRange<>(resources, data))));
    }
}
