package fr.theorozier.webstreamer.display.source;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class NullDisplaySource implements DisplaySource {

	public static final NullDisplaySource INSTANCE = new NullDisplaySource();

	public static final String TYPE = "none";

	private NullDisplaySource() { }

	@Override
	public String getType() {
		return TYPE;
	}

	@Override
	public StreamSpec getStream() {
		return null;
	}

	@Override
	public void resetUri() {

	}

	@Override
	public String getStatus() {
		return "NONE";
	}

	@Override
	public void write(ValueOutput output) {

	}

	@Override
	public void read(ValueInput input) {

	}

}
