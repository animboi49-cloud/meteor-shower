package meteorshower;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MeteorShowers implements ModInitializer {
	public static final String MOD_ID = "meteor-showers";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		MeteorConfig config = MeteorConfig.load();
		MeteorShowerManager manager = new MeteorShowerManager(config);

		ServerTickEvents.END_SERVER_TICK.register(manager::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> manager.reset());
		CommandRegistrationCallback.EVENT.register(
				(dispatcher, registryAccess, environment) -> MeteorCommand.register(dispatcher, manager));

		LOGGER.info("Meteor Showers loaded. Use /meteorshower start to trigger one.");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
