package fr.planetmc.mod.mixin;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.functions.CommandFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ServerFunctionLibrary;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/** Accès à la liste des fonctions chargées : le mod y ajoute les siennes sans /reload. */
@Mixin(ServerFunctionLibrary.class)
public interface BibliothequeFonctionsAccess {
    @Accessor("functions")
    Map<ResourceLocation, CommandFunction<CommandSourceStack>> planetmc$fonctions();

    @Mutable
    @Accessor("functions")
    void planetmc$setFonctions(Map<ResourceLocation, CommandFunction<CommandSourceStack>> f);
}
