# Ruminate

Holographic build hints for NeoForge 1.21.1 mods: translucent ghost blocks, fluids and items, glowing outlines, sliding flow arrows, floating pointers and icons, animated paths, step-by-step blueprints and floating labels that show the player what goes where.

## Depending on it

```groovy
repositories {
    mavenCentral()
}

dependencies {
    implementation "io.github.multyfora:ruminate:0.7.1"
}
```

To work against a local checkout instead, run `./gradlew publishToMavenLocal` here and add `mavenLocal()`, or put this folder next to your mod and add `includeBuild('../ruminate-1.21.1')` to your `settings.gradle`.

In your `neoforge.mods.toml`:

```toml
[[dependencies.yourmod]]
    modId="ruminate"
    type="required"
    versionRange="[0.7.1,)"
    ordering="NONE"
    side="CLIENT"
```

## Using it

Register sources once, from client-only code (your client setup, or the client branch of your mod constructor). A source is called a few times a second while it is visible and returns the hints that should exist right now. Ruminate keeps hints with the same id at the same block alive between calls and fades the rest out.

```java
Ruminate.register(ResourceLocation.fromNamespaceAndPath("mymod", "boiler"), BoilerBlockEntity.class,
        (boiler, hints) -> {
            if (!boiler.isFormed()) {
                return;
            }
            BlockPos inlet = boiler.getBlockPos().above(2);
            hints.add(Hint.place(inlet, Blocks.HOPPER.defaultBlockState())
                    .color(0x5A9DF0)
                    .label(Component.literal("Fuel in"), Blocks.HOPPER.getName())
                    .arrows(Direction.DOWN));
        })
        .visibleWhen(player -> player.getMainHandItem().is(Items.SPYGLASS))
        .reach(8);
```

`Ruminate.register(id, hints -> ...)` registers a source that is not tied to block entities: use `hints.level()`, `hints.player()` and `hints.eye()` to find what to show.

### Hint kinds

| Factory | What it shows |
|---|---|
| `Hint.place(pos, state)` | Ghost of `state`. Turns into a red "in the way" box if another block sits there, turns amber with an arrow showing the right facing if the right block is there in the wrong orientation, and finishes with a green flash once it is placed correctly, unless you call `done(...)` yourself. |
| `Hint.ghost(pos, state)` | Ghost of `state`, without the occupancy checks. |
| `Hint.fluid(pos, fluid)` | Ghost of a fluid source, with the same checks as `place`: done once a source of that fluid is there. |
| `Hint.item(pos, stack)` / `Hint.item(vec, stack)` | A floating, spinning ghost of an item, inside a block outline or at a point. |
| `Hint.entity(pos, ghost)` / `Hint.entity(feet, ghost)` / `Hint.entity(pos, EntityType)` | A see-through, animated mob standing on a block or at a point. See Entity ghosts. |
| `Hint.player(pos)` / `Hint.player(feet)` | A ghost that looks like the player. |
| `Hint.box(pos)` / `Hint.box(aabb)` | Outline of a block or box. |
| `Hint.outline(frame)` | Any outline built with `Frame`. |
| `Hint.arrow(from, to)` | A floating arrow from one point to another. |
| `Hint.pointAt(pos, side)` | A floating arrow outside `side` of a block, pointing at it. |
| `Hint.icon(vec, icon)` / `Hint.icon(pos, icon)` | A floating icon that always faces the player. |
| `Hint.path(points...)` | A line through the points, with glowing dashes running from the first to the last. |
| `Hint.route(blocks...)` | A path through the centres of blocks. |
| `Hint.link(from, to[, lift])` | A path arcing from one point to another, for wireless links and the like. |

### Builder options

| Method | Effect |
|---|---|
| `id(String)` | Name that keeps the hint the same between refreshes, combined with its block. |
| `at(BlockPos)` | The block the hint belongs to, when it is not the box's centre. |
| `color(rgb)` | Ghost tint, outline, arrows and label border. |
| `label(title, details...)` | Floating panel: coloured title, grey detail lines. |
| `labelAbove()` / `labelAbove(gap)` / `labelBeside()` / `labelAt(Vec3)` | Where the panel sits. |
| `arrows(Direction)` | Chevrons sliding along the box in that direction. |
| `pointer(side[, length])` / `pointer(from, to)` / `pointer(Pointer)` | Adds a floating arrow pointing at a side of the box, or between two points. |
| `icon(Icon[, size])` / `iconAt(Vec3)` | An icon shown inside the label, or floating above the box when there is no label or `iconAt` is set. |
| `item(stack[, at])` / `itemScale(scale)` | A floating item ghost, at the box centre unless placed. |
| `fluid(fluid)` | A fluid ghost in the hint's block. |
| `entity(EntityGhost[, feet])` | An entity ghost, standing at the bottom centre of the box unless placed. |
| `spin(axis, radiansPerSecond)` | Spins the ghost model. |
| `part(Supplier<BakedModel>[, rotation])` | Extra models drawn with the ghost, such as a PartialModel's `::get`. |
| `frame(Frame)` / `noFrame()` / `box(AABB)` | Custom outline or bounds. |
| `alert()` | Red, stronger pulse. |
| `blocked()` | Red filled box, no ghost or arrows. |
| `done(boolean)` | `true` flashes green and removes the hint. |
| `matchOrientation()` / `matchBlock()` / `matchAll()` / `matchProperties(props...)` / `matches(predicate)` | What counts as placed. The default, `matchOrientation()`, compares the block and its facing, axis, rotation, half and slab type, and ignores things like `waterlogged` or fence connections. |

### Blueprints

A blueprint is a set of blocks placed relative to an origin. It shows a `place` hint for each missing block, plus a panel with the progress.

```java
Blueprint boiler = Blueprint.builder()
        .fill(new BlockPos(0, 0, 0), new BlockPos(2, 0, 2), Blocks.BRICKS.defaultBlockState())
        .step()
        .block(1, 1, 1, Blocks.FURNACE.defaultBlockState())
        .build();

Blueprint.Progress progress = hints.add(boiler.show(origin)
        .rotate(Rotation.CLOCKWISE_90)
        .label(Component.literal("Boiler"))
        .color(0xF0A05A)
        .limit(8));
```

- `Blueprint.load(id)` reads a structure file saved with a structure block from `assets/<namespace>/blueprints/<path>.nbt`. It is cached and reloaded with resource packs. `Blueprint.fromTemplate(template)`, `Blueprint.fromNbt(tag)` and `Blueprint.of(map)` cover the other sources.
- `step()` in the builder starts a new step: only the first unfinished step is shown, unless `allSteps()` is set. `byLayer()` turns every Y layer into a step, so the build goes bottom up.
- The view takes `rotate`, `mirror`, `color`, `id`, `label`, `labelAt`, `noLabel`, `outline` (outline of the whole build), `limit(n)` (the next n missing blocks only), the same `match...` options as hints, and `style(builder -> ...)` to change every block hint.
- `progress(level)` gives the `Progress` without showing anything.

### Entity ghosts

An `EntityGhost` describes a mob or player to show. Ruminate makes a real client-side entity from it, ticks it every game tick and draws it with its own renderer, so models, layers, held items, armour and animations all work as they do in the world, including mobs from other mods. It never joins the world: it does not move, collide, make sounds or spawn particles.

```java
hints.add(Hint.entity(pos, EntityGhost.of(EntityType.WARDEN)
                .animation("roar", 90)
                .facePlayer())
        .label(Component.literal("Calm it down")));

hints.add(Hint.player(pos).entity(EntityGhost.player()
        .walking()
        .swinging(20)
        .holding(new ItemStack(Items.DIAMOND_PICKAXE))));
```

- `EntityGhost.of(type[, setup])` makes any entity type. `setup` runs once on the new entity, for things like `Camel::sitDown` or a sheep's colour. `nbt(tag)` loads entity data the way `/summon` does.
- `EntityGhost.player()` looks like the player; `player(name)` looks up a player's skin by name; `player(profile)` takes a `GameProfile`; `player(texture, slim)` uses a skin texture from your mod.
- `animation(name[, everyTicks])` plays one of the entity's own keyframe animations, the `AnimationState` fields that mobs such as the warden, camel, frog, sniffer and breeze use. Names are matched without case and without an `AnimationState` or `Animation` suffix, so `"roar"` finds `roarAnimationState`. With `everyTicks` it restarts that often; without it, it runs once and holds, or loops if the animation loops. `/ruminate debug` lists the names each shown ghost has.
- Classic mobs and players animate from motion: `walking([speed])` swings the legs, `swinging([everyTicks])` swings the main arm, `crouching()` and `pose(Pose)` set the pose.
- `yaw(degrees)` and `facing(Direction)` turn it, `lookAtPlayer()` turns its head to follow the player and `facePlayer()` turns the whole body.
- `holding(stack)`, `equip(slot, stack)`, `baby()` and `scale(scale)` change how it looks. `update(entity -> ...)` runs every tick, after the entity's own tick, for anything else.
- `frozen()` stops it ticking and `particles()` lets it spawn its particles, such as a blaze's smoke.

### Icons

`Icon.sprite(id)` uses any GUI sprite, from vanilla or from your mod's `textures/gui/sprites`. `Icon.texture(id[, width, height])` uses a whole texture, and `region(x, y, w, h)` cuts a part of either, in pixels. `Icon.item(stack)` draws an item. `tint(rgb)` colours sprites and textures. Ready-made vanilla icons: `CHECK`, `CROSS`, `TICK`, `INFO`, `WARNING`, `ARROW`, `HEART`, `SEARCH`, `PICKAXE`, `MOUSE`, `RIGHT_CLICK`, `REDSTONE`, `REDSTONE_OFF`.

### Frames

```java
Frame ring = Frame.builder()
        .prism(Frame.polygon(centre, right, up, 1, 0, 0, 1, -1, 0, 0, -1), depth)
        .line(a, b)
        .fill(box)
        .sweep(rings, step)
        .build();
```

`Frame.box(aabb)` and `Frame.filledBox(aabb)` cover the common cases.

### Source options

`visibleWhen(Predicate<Player>)`, `range(blocks)` (default 26), `labelRange(blocks)` (default 12), `reach(blocks)` for block entity sources (default 16: how far from the block entity its hints may go), and `remove()`.

## For players

- The **Cycle build hints** key (unbound by default, under Controls > Ruminate) switches between Full, Minimal (outlines, arrows and icons only) and Off.
- The client config (`config/ruminate-client.toml`, or the Mods screen) sets the mode, ghost and outline opacity, label size, how many labels show at once, a colourblind palette (orange, blue and yellow instead of red, green and amber) and whether hints show faintly through walls.
- `/ruminate mode <full|minimal|off>` sets the mode, and `/ruminate debug` lists every source, whether it is visible or failing, how many hints it shows and how long a refresh takes.
