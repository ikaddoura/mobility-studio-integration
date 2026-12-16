package de.mobilitystudio.config;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.matsim.contrib.common.util.ReflectiveConfigGroupWithConfigurableParameterSets;
import org.matsim.core.config.Config;
import org.matsim.core.config.ConfigGroup;
import org.matsim.core.config.ConfigUtils;
import org.reflections.Reflections;
import org.reflections.scanners.Scanners;

/**
 * The config groups that MATSim and the contribs on the classpath offer, and which of them are parameter sets of
 * which module. Scanned once, on first use.
 */
public final class ConfigGroupCatalog {

	private static final Logger log = LogManager.getLogger(ConfigGroupCatalog.class);

	private static Map<String, Class<? extends ConfigGroup>> groupsByName;
	private static Set<Class<?>> parameterSetClasses;
	private static final Map<Class<?>, Boolean> knowsParameterSets = new HashMap<>();

	private ConfigGroupCatalog() {
	}

	/** All config groups that can be made without arguments, by their name. */
	static synchronized Map<String, Class<? extends ConfigGroup>> groupsByName() {
		if (groupsByName != null) return groupsByName;
		Map<String, Class<? extends ConfigGroup>> found = new TreeMap<>();
		try {
			Reflections reflections = new Reflections("org.matsim.contrib", "ch.sbb.matsim",
					"org.matsim.core.config.groups", Scanners.SubTypes);
			for (Class<? extends ConfigGroup> c : reflections.getSubTypesOf(ConfigGroup.class)) {
				if (Modifier.isAbstract(c.getModifiers())) continue;
				try {
					found.putIfAbsent(c.getDeclaredConstructor().newInstance().getName(), c);
				} catch (Throwable e) {
					// no constructor without arguments, or it needs more than it gets here
				}
			}
		} catch (Throwable e) {
			log.warn("Could not scan for config groups: " + e.getMessage());
		}
		groupsByName = Collections.unmodifiableMap(found);
		return groupsByName;
	}

	/**
	 * The config groups that are a module of their own: those that are not a parameter set of another module, such
	 * as DRT's {@code drt} (in {@code multiModeDrt}) or {@code prebooking} (in {@code drt}).
	 */
	static synchronized Map<String, Class<? extends ConfigGroup>> modulesByName() {
		if (parameterSetClasses == null) {
			Set<Class<?>> setClasses = new HashSet<>();
			for (Class<? extends ConfigGroup> c : groupsByName().values()) {
				try {
					ConfigGroup group = c.getDeclaredConstructor().newInstance();
					for (String type : parameterSetTypes(group)) {
						ConfigGroup set = createSet(group, type);
						if (set != null && set.getClass() != ConfigGroup.class) setClasses.add(set.getClass());
					}
				} catch (Throwable e) {
					// as in groupsByName()
				}
			}
			parameterSetClasses = setClasses;
		}
		Map<String, Class<? extends ConfigGroup>> modules = new TreeMap<>();
		for (Map.Entry<String, Class<? extends ConfigGroup>> e : groupsByName().entrySet()) {
			if (!parameterSetClasses.contains(e.getValue())) modules.put(e.getKey(), e.getValue());
		}
		return modules;
	}

	/**
	 * Reads a config with the modules it names typed, as DrtConfigGroup for multiModeDrt's drt, so that the editor
	 * knows their parameters and parameter sets. A plain read (MATSim's) knows only the core's modules and makes the
	 * others untyped groups. Falls back to the plain read if the typed one fails, e.g. for an outdated parameter.
	 *
	 * @param base   a new config to read into: with the core's modules or empty
	 * @param reader reads the XML into the config it is given
	 */
	static Config readTyped(Supplier<Config> base, Consumer<Config> reader) {
		Config plain = base.get();
		reader.accept(plain);

		Map<String, Class<? extends ConfigGroup>> modules = modulesByName();
		Config typed = base.get();
		boolean anyTyped = false;
		for (ConfigGroup module : plain.getModules().values()) {
			Class<? extends ConfigGroup> c = modules.get(module.getName());
			if (module.getClass() != ConfigGroup.class || c == null) continue;
			try {
				typed.addModule(c.getDeclaredConstructor().newInstance());
				anyTyped = true;
			} catch (Throwable e) {
				// stays untyped
			}
		}
		if (!anyTyped) return plain;
		try {
			reader.accept(typed);
			return typed;
		} catch (Throwable e) {
			log.warn("Could not read the config with typed modules, editing it untyped: " + e.getMessage());
			return plain;
		}
	}

	/** Reads the config file with its modules typed; see {@link #readTyped(Supplier, Consumer)}. */
	public static Config loadTyped(String path) {
		return readTyped(ConfigUtils::createConfig, config -> ConfigUtils.loadConfig(config, path));
	}

	/** Whether the group can make any parameter sets; remembered for each class, unlike {@link #parameterSetTypes}. */
	static synchronized boolean knowsParameterSets(ConfigGroup group) {
		return knowsParameterSets.computeIfAbsent(group.getClass(), c -> !parameterSetTypes(group).isEmpty());
	}

	/** The types of parameter sets that the group can make, sorted. */
	static Set<String> parameterSetTypes(ConfigGroup group) {
		Set<String> types = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

		// 1. Groups with addXxx(SomeParams) methods, as the core's scoring and replanning.
		for (Method method : group.getClass().getMethods()) {
			if (method.getName().startsWith("add") && method.getName().length() > 3 && method.getParameterCount() == 1
					&& ConfigGroup.class.isAssignableFrom(method.getParameterTypes()[0])
					&& !method.getName().equals("addParameterSet")) {
				String name = method.getName().substring(3);
				String type = Character.toLowerCase(name.charAt(0)) + name.substring(1);
				if (createSet(group, type) != null) types.add(type);
			}
		}

		// 2. Groups that declare their sets, as DRT: prebooking, drtfare, rebalancing, ...
		types.addAll(declaredSetTypes(group));

		// 3. Any other known group that this one makes as a set of its own type, as multiModeDrt makes drt; and the
		//    types that the group's nested classes name, for sets that cannot be made from outside, as scoring's
		//    scoringParameters (private constructors, private addScoringParameters).
		Set<String> candidates = new TreeSet<>(groupsByName().keySet());
		candidates.addAll(nestedSetTypeNames(group.getClass()));
		for (String type : candidates) {
			if (types.contains(type)) continue;
			ConfigGroup set = createSet(group, type);
			// The plain ConfigGroup is what ConfigGroup.createParameterSet makes for any type: not a known set.
			if (set != null && set.getClass() != ConfigGroup.class && type.equals(set.getName())) types.add(type);
		}
		return types;
	}

	/**
	 * Whether the group takes at most one set of each type, as DRT does: then a type that is there already cannot be
	 * added.
	 */
	static boolean oneSetPerType(ConfigGroup group) {
		return group instanceof ReflectiveConfigGroupWithConfigurableParameterSets;
	}

	@SuppressWarnings("unchecked")
	private static Set<String> declaredSetTypes(ConfigGroup group) {
		// ReflectiveConfigGroupWithConfigurableParameterSets keeps its definitions private and offers no getter.
		for (Class<?> c = group.getClass(); c != null && c != ConfigGroup.class; c = c.getSuperclass()) {
			try {
				Field field = c.getDeclaredField("definitions");
				field.setAccessible(true);
				Object value = field.get(group);
				if (value instanceof Map<?, ?> map) return new HashSet<>((Set<String>) map.keySet());
			} catch (NoSuchFieldException e) {
				// look in the superclass
			} catch (Throwable e) {
				return Set.of();
			}
		}
		return Set.of();
	}

	/** The values of the constants SET_TYPE, SET_NAME and GROUP_NAME in the nested classes of the class. */
	private static Set<String> nestedSetTypeNames(Class<?> groupClass) {
		Set<String> names = new HashSet<>();
		for (Class<?> c = groupClass; c != null && c != ConfigGroup.class; c = c.getSuperclass()) {
			for (Class<?> nested : c.getDeclaredClasses()) {
				for (String constant : new String[] { "SET_TYPE", "SET_NAME", "GROUP_NAME" }) {
					try {
						Field field = nested.getDeclaredField(constant);
						if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
							field.setAccessible(true);
							Object value = field.get(null);
							if (value != null) names.add(value.toString());
						}
					} catch (Throwable e) {
						// no such constant
					}
				}
			}
		}
		return names;
	}

	private static ConfigGroup createSet(ConfigGroup group, String type) {
		try {
			return group.createParameterSet(type);
		} catch (Throwable e) {
			return null;
		}
	}
}
