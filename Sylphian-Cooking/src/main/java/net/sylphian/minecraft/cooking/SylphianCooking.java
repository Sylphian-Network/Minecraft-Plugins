package net.sylphian.minecraft.cooking;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.sylphian.minecraft.cooking.commands.CookbookCommand;
import net.sylphian.minecraft.cooking.commands.SylphianCookingCommand;
import net.sylphian.minecraft.cooking.config.CookingConfig;
import net.sylphian.minecraft.cooking.config.FuelConfigLoader;
import net.sylphian.minecraft.cooking.config.RecipeConfigLoader;
import net.sylphian.minecraft.cooking.gui.CookingStationGui;
import net.sylphian.minecraft.cooking.gui.RecipeBookMenu;
import net.sylphian.minecraft.cooking.item.CookingItemProvider;
import net.sylphian.minecraft.cooking.listener.CookingStationListener;
import net.sylphian.minecraft.cooking.listener.RecipeBookListener;
import net.sylphian.minecraft.cooking.recipe.CookingRecipe;
import net.sylphian.minecraft.cooking.db.migrations.Migration001CreateCookingMastery;
import net.sylphian.minecraft.cooking.db.repositories.CookingMasteryRepository;
import net.sylphian.minecraft.cooking.mastery.CookingMasteryManager;
import net.sylphian.minecraft.cooking.skill.SkillsBridge;
import net.sylphian.minecraft.cooking.bridge.QuestsBridge;
import net.sylphian.minecraft.database.DatabaseService;
import net.sylphian.minecraft.cooking.station.CookingStationService;
import net.sylphian.minecraft.items.item.ItemRegistry;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.List;
import java.util.Map;

/**
 * Main plugin class for Sylphian-Cooking.
 *
 * <p>Wires together config loading, the cooking station service, event listeners,
 * and the Sylphian-Items item registry on enable; tears everything down on disable.</p>
 */
public final class SylphianCooking extends JavaPlugin {

    private CookingStationService stationService;
    private CookingItemProvider itemProvider;
    private CookingMasteryRepository masteryRepository;
    private RecipeBookMenu recipeBookMenu;
    private SkillsBridge skillsBridge;
    private QuestsBridge questsBridge;

    private File recipesFile;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        if (getResource("recipes.yml") != null && !new File(getDataFolder(), "recipes.yml").exists()) {
            saveResource("recipes.yml", false);
            getLogger().warning("No recipes.yml found. Generating a default recipes file.");
        }

        recipesFile = new File(getDataFolder(), "recipes.yml");

        List<CookingRecipe> recipes = loadRecipes();
        Map<Material, Integer> fuels = loadFuels();
        CookingConfig cookingConfig = CookingConfig.from(getConfig());

        CookingStationGui gui = new CookingStationGui();

        stationService = new CookingStationService(this, recipes, fuels, gui, cookingConfig);
        stationService.start();

        itemProvider = new CookingItemProvider(recipes);
        ItemRegistry.register(itemProvider);

        getServer().getPluginManager().registerEvents(new CookingStationListener(this, stationService), this);

        DatabaseService.registerMigrations(List.of(
                new Migration001CreateCookingMastery()
        ));
        DatabaseService.runMigrations("Sylphian-Cooking", getLogger());

        masteryRepository = new CookingMasteryRepository(
                DatabaseService.getJdbi(),
                DatabaseService.getExecutor()
        );

        CookingMasteryManager masteryManager = new CookingMasteryManager(masteryRepository, getLogger());
        getServer().getPluginManager().registerEvents(masteryManager, this);
        stationService.setMasteryAccessor(masteryManager);
        masteryManager.seedOnlinePlayers(
                getServer().getOnlinePlayers().stream().map(Entity::getUniqueId).toList()
        );

        recipeBookMenu = new RecipeBookMenu(recipes, cookingConfig, masteryManager);
        getServer().getPluginManager().registerEvents(new RecipeBookListener(), this);

        new SylphianCookingCommand(this).register();
        new CookbookCommand(recipeBookMenu).register();

        if (getServer().getPluginManager().getPlugin("Sylphian-Skills") != null) {
            skillsBridge = new SkillsBridge(this, stationService);
        }

        if (getServer().getPluginManager().getPlugin("Sylphian-Quests") != null) {
            questsBridge = new QuestsBridge();
            questsBridge.registerObjectiveTypes();
            getServer().getPluginManager().registerEvents(questsBridge, this);
        }

        getLogger().info("Sylphian Cooking enabled! [" + recipes.size() + " recipe(s) loaded]");
    }

    @Override
    public void onDisable() {
        if (questsBridge != null) {
            questsBridge.unregisterObjectiveTypes();
            HandlerList.unregisterAll(questsBridge);
            questsBridge = null;
        }
        if (skillsBridge != null) skillsBridge.unregister();
        if (stationService != null) stationService.shutdown();
        ItemRegistry.unregister("sylphian-cooking");
        getLogger().info("Sylphian Cooking disabled.");
    }

    /** @return the cooking station service */
    public CookingStationService getStationService() { return stationService; }

    /** @return the mastery repository */
    public CookingMasteryRepository getMasteryRepository() { return masteryRepository; }

    private List<CookingRecipe> loadRecipes() {
        FileConfiguration recipesConfig = YamlConfiguration.loadConfiguration(recipesFile);
        return new RecipeConfigLoader(recipesConfig, getLogger()).loadRecipes();
    }

    private Map<Material, Integer> loadFuels() {
        return new FuelConfigLoader(getConfig(), getLogger()).loadFuels();
    }

    /**
     * Reloads {@code config.yml} and {@code recipes.yml} from disk and pushes updated
     * data into the running service without restarting the plugin.
     *
     * @param sender the command sender to notify of success or failure, or null if called internally
     */
    public void reload(CommandSender sender) {
        try {
            reloadConfig();
            List<CookingRecipe> recipes = new RecipeConfigLoader(
                    YamlConfiguration.loadConfiguration(new File(getDataFolder(), "recipes.yml")),
                    getLogger()).loadRecipes();
            Map<Material, Integer> fuels = new FuelConfigLoader(
                    getConfig(), getLogger()).loadFuels();

            CookingConfig cookingConfig = CookingConfig.from(getConfig());
            stationService.reload(recipes, fuels, cookingConfig);
            recipeBookMenu.reload(recipes, cookingConfig);
            itemProvider.reload(recipes);
            if (skillsBridge != null) skillsBridge.reload();

            getLogger().info("Configuration reloaded successfully.");
            if (sender != null)
                sender.sendMessage(Component.text("Sylphian Cooking reloaded successfully.", NamedTextColor.GREEN));
        } catch (Exception e) {
            getLogger().severe("Failed to reload; keeping existing configuration. Error: " + e.getMessage());
            if (sender != null)
                sender.sendMessage(Component.text("Reload failed. Check console for details.", NamedTextColor.RED));
        }
    }
}
