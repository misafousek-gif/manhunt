package cz.manhunt;

import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LadderBlock;
import net.minecraft.block.enums.BedPart;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.LongDoorInteractGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.ChickenEntity;
import net.minecraft.entity.passive.CowEntity;
import net.minecraft.entity.passive.PigEntity;
import net.minecraft.entity.passive.RabbitEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.DyeableItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.AxeItem;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.tag.BlockTags;
import net.minecraft.tag.FluidTags;
import net.minecraft.tag.ItemTags;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * AI hunter, který hraje Minecraft:
 * těží dřevo/kámen/železo/diamanty (vein miner + auto-smelt), craftí nástroje, zbroj, štít,
 * kbelík, žebříky a postel, loví zvířata a jí, staví mosty a pilíře, tuneluje,
 * dělá MLG (voda, prachový sníh, seno, žebřík - ne vždy trefí), po smrti si jde pro věci
 * a následuje tě přes portály.
 */
public class HunterEntity extends HostileEntity {
    private enum Task { IDLE, HUNT, GATHER_BLOCK, GATHER_ENTITY, LOOT, PORTAL, GIVE, FLEE }

    /** Rychlost jako hráč: chůze a sprint (stejné na všech obtížnostech). */
    private static final double WALK_SPEED = 0.313;
    private static final double SPRINT_SPEED = 0.357;
    private enum Kind { NONE, WOOD, STONE, IRON, GOLD, DIAMOND, WATER, DIG }

    private int hunterIndex;
    private int generation;
    private ManhuntDifficulty difficulty = ManhuntDifficulty.MEDIUM;

    private final SimpleInventory inventory = new SimpleInventory(36);
    private boolean hasBed;
    /** true = jde hned po hráči, false = nejdřív se vybaví (rozhoduje se při každém spawnu) */
    private boolean rush;
    /** "povaha" = v jakém pořadí si craftí věci */
    private long personality;
    private List<HunterKit.Recipe> recipeOrder;

    // úkoly
    private Task task = Task.IDLE;
    private boolean replanNow;
    private int scanCooldown;
    private BlockPos gatherPos;
    private Kind gatherKind = Kind.NONE;
    private int gatherTicks;
    private LivingEntity gatherEntity;
    private Direction digDir;
    private final Set<Long> blacklist = new HashSet<>();
    private ItemEntity lootItem;

    // start bez náskoku: krčí se dokola kolem hráče
    private boolean circling;
    private float circleAngle;

    // tým: házení věcí parťákům
    private HunterEntity giveTarget;
    private HunterEntity craftMate;
    private BlockPos portalGoal;

    // crafting / jídlo / štít
    private BlockPos tablePos;
    private int craftTicks;
    private int eatTicks;
    private ItemStack eatingStack = ItemStack.EMPTY;
    private int shieldTicks;

    // "přemýšlení" v boji
    private int strafeTicks;
    private float strafeDir = 1f;
    private int backoffTicks;
    private int fleeTicks;

    // plavání pod vodou jako hráč
    private boolean diving;
    private boolean surfacing;

    // MLG
    private boolean clutchTried;
    private BlockPos clutchPos;
    private Item clutchReturn;
    private int clutchTimer;

    // pohyb / zaseknutí
    private Vec3d lastPos;
    private int stuckTicks;
    private int buildCooldown;
    private boolean pillaring;
    private int pillarBaseY;
    private int pillarTimer;

    // kopání: 0 nic, 1 těžba suroviny, 2 tunelování
    private BlockPos breakingPos;
    private int breakMode;
    private float breakProgress;
    private int breakTotal;
    private int lastBreakStage = -1;

    public HunterEntity(EntityType<? extends HostileEntity> type, World world) {
        super(type, world);
        this.experiencePoints = 10;
        this.setPersistent();
        if (this.getNavigation() instanceof MobNavigation nav) {
            nav.setCanPathThroughDoors(true);
            nav.setCanEnterOpenDoors(true);
            nav.setCanSwim(true);
        }
        // zbroj a štít vypadnou vždy, v ruce drží jen "kopii" věci z inventáře
        for (EquipmentSlot slot : EquipmentSlot.values()) this.setEquipmentDropChance(slot, 2.0f);
        this.setEquipmentDropChance(EquipmentSlot.MAINHAND, 0.0f);
        this.personality = this.random.nextLong();
    }

    public static DefaultAttributeContainer.Builder createHunterAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, WALK_SPEED)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 1.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64.0)
                .add(EntityAttributes.GENERIC_ARMOR, 0.0);
    }

    @Override
    protected void initGoals() {
        // plavání: drží se na hladině jen když se potřebuje nadechnout (nebo je v lávě), jinak plave pod vodou
        this.goalSelector.add(0, new SwimGoal(this) {
            @Override
            public boolean canStart() {
                return super.canStart() && (HunterEntity.this.isInLava() || !HunterEntity.this.diving);
            }

            @Override
            public boolean shouldContinue() {
                return canStart();
            }
        });
        this.goalSelector.add(2, new MeleeAttackGoal(this, 1.0, true));
        this.goalSelector.add(3, new LongDoorInteractGoal(this, true));
        this.goalSelector.add(8, new LookAroundGoal(this));
    }

    // ================================================================== setup (volá ManhuntGame)

    public void setup(int index, int gen, ManhuntDifficulty diff) {
        this.hunterIndex = index;
        this.generation = gen;
        this.difficulty = diff;
        this.setCustomName(Text.literal("Hunter " + index).formatted(Formatting.RED));
        this.setCustomNameVisible(true);
        applyDifficultyAttributes();
    }

    private void applyDifficultyAttributes() {
        EntityAttributeInstance speed = this.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(WALK_SPEED);
        EntityAttributeInstance dmg = this.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(difficulty.baseDamage);
    }

    public int getHunterIndex() { return hunterIndex; }
    public int getGeneration() { return generation; }
    public SimpleInventory getInventory() { return inventory; }
    public boolean hasBed() { return hasBed; }
    public void setHasBed(boolean b) { hasBed = b; }

    public void setRush(boolean r) { rush = r; }
    public boolean isRush() { return rush; }

    public void startCircling(float angle) {
        circling = true;
        circleAngle = angle;
        this.setSneaking(true);
        this.setPose(EntityPose.CROUCHING);
    }

    public boolean isCircling() { return circling; }

    /** Hon začal: přestane se krčit a rozhodne se (rush = hned po hráči). */
    public void release(boolean rushNow) {
        circling = false;
        rush = rushNow;
        this.setSneaking(false);
        this.setPose(EntityPose.STANDING);
        replanNow = true;
    }

    private void tickCircle(ServerPlayerEntity runner) {
        this.setTarget(null);
        run(false);
        if (runner == null || runner.world != this.world) return;
        circleAngle += 0.04f;
        double x = runner.getX() + Math.cos(circleAngle) * 4.0;
        double z = runner.getZ() + Math.sin(circleAngle) * 4.0;
        this.getMoveControl().moveTo(x, runner.getY(), z, 0.55);
        this.getLookControl().lookAt(runner, 30.0f, 30.0f);
    }

    public List<HunterKit.Recipe> getRecipeOrder() {
        if (recipeOrder == null) recipeOrder = HunterKit.shuffledRecipes(personality);
        return recipeOrder;
    }

    /** Startovní výbava z menu (jen na začátku hry). */
    public void giveStarterGear(int armorTier, int swordTier) {
        equipStack(EquipmentSlot.HEAD, armorPiece(armorTier, EquipmentSlot.HEAD));
        equipStack(EquipmentSlot.CHEST, armorPiece(armorTier, EquipmentSlot.CHEST));
        equipStack(EquipmentSlot.LEGS, armorPiece(armorTier, EquipmentSlot.LEGS));
        equipStack(EquipmentSlot.FEET, armorPiece(armorTier, EquipmentSlot.FEET));
        Item sword = switch (swordTier) {
            case 1 -> Items.WOODEN_SWORD;
            case 2 -> Items.STONE_SWORD;
            case 3 -> Items.IRON_SWORD;
            case 4 -> Items.DIAMOND_SWORD;
            default -> null;
        };
        if (sword != null) inventory.addStack(new ItemStack(sword));
        holdWeapon();
    }

    private static ItemStack armorPiece(int tier, EquipmentSlot slot) {
        Item item;
        switch (tier) {
            case 1 -> item = switch (slot) {
                case HEAD -> Items.LEATHER_HELMET;
                case CHEST -> Items.LEATHER_CHESTPLATE;
                case LEGS -> Items.LEATHER_LEGGINGS;
                default -> Items.LEATHER_BOOTS;
            };
            case 2 -> item = switch (slot) {
                case HEAD -> Items.IRON_HELMET;
                case CHEST -> Items.IRON_CHESTPLATE;
                case LEGS -> Items.IRON_LEGGINGS;
                default -> Items.IRON_BOOTS;
            };
            case 3 -> item = switch (slot) {
                case HEAD -> Items.DIAMOND_HELMET;
                case CHEST -> Items.DIAMOND_CHESTPLATE;
                case LEGS -> Items.DIAMOND_LEGGINGS;
                default -> Items.DIAMOND_BOOTS;
            };
            default -> { return ItemStack.EMPTY; }
        }
        ItemStack stack = new ItemStack(item);
        if (item instanceof DyeableItem dyeable) dyeable.setColor(stack, 0xA02020);
        return stack;
    }

    // ================================================================== hlavní smyčka

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(this.world instanceof ServerWorld sw)) return;
        if (buildCooldown > 0) buildCooldown--;
        if (shieldTicks > 0 && --shieldTicks == 0) this.stopUsingItem();

        if (difficulty.regenTicks > 0 && this.age % difficulty.regenTicks == 0
                && this.getHealth() < this.getMaxHealth() && this.hurtTime == 0) {
            this.heal(1.0f);
        }

        if (this.age % 2 == 0) pickUpItems();
        tickClutch();

        ServerPlayerEntity runner = ManhuntGame.getRunner(sw.getServer());
        if (circling) { tickCircle(runner); return; }

        if (eatTicks > 0) { tickEating(runner); return; }
        if (craftTicks > 0) { tickCrafting(); return; }

        // v boji přemýšlí každých 5 ticků: mám málo HP? -> utéct
        if (task == Task.HUNT && this.age % 5 == 0 && shouldFlee(runner)) {
            setTask(Task.FLEE);
            fleeTicks = 0;
        }

        if (this.age % 20 == 0 || replanNow) {
            replanNow = false;
            equipBestGear();
            planTask(sw, runner);
            if (eatTicks > 0 || craftTicks > 0) return;
        }

        switch (task) {
            case HUNT -> tickHunt(runner);
            case GATHER_BLOCK -> tickGatherBlock();
            case GATHER_ENTITY -> tickGatherEntity();
            case LOOT -> tickLoot();
            case PORTAL -> tickPortalTask();
            case GIVE -> tickGive();
            case FLEE -> tickFlee(runner);
            default -> run(false);
        }
        sprintJump(runner);
        tickSwim();
    }

    /**
     * Plavání jako hráč: ve hluboké vodě se ponoří kousek pod hladinu a plave (rychleji, když jde po hráči).
     * Když mu dochází dech, vyplave, nadechne se a zase se ponoří.
     */
    private void tickSwim() {
        boolean inWater = this.isTouchingWater() && !this.isInLava();
        BlockPos feet = this.getBlockPos();
        boolean deep = inWater && this.world.getFluidState(feet).isIn(FluidTags.WATER)
                && this.world.getFluidState(feet.down()).isIn(FluidTags.WATER);
        if (!deep || circling) {
            diving = false;
            surfacing = false;
            if (this.getPose() == EntityPose.SWIMMING) this.setPose(EntityPose.STANDING);
            this.setSwimming(false);
            return;
        }

        // dech: pod 4 bublinami vyplave, nahoře počká, až má plný dech
        if (this.getAir() < 80) surfacing = true;
        if (surfacing && !this.isSubmergedInWater() && this.getAir() >= this.getMaxAir() - 10) surfacing = false;

        MoveControl mc = this.getMoveControl();
        boolean moving = mc.isMoving() || !this.getNavigation().isIdle() || task == Task.HUNT || task == Task.FLEE;
        diving = moving && !surfacing;

        if (surfacing) {
            if (this.getPose() == EntityPose.SWIMMING) this.setPose(EntityPose.STANDING);
            this.setSwimming(false);
            if (this.isSubmergedInWater()) this.addVelocity(0, 0.06, 0); // rychle nahoru pro vzduch
            return;
        }
        if (!diving) {
            if (this.getPose() == EntityPose.SWIMMING) this.setPose(EntityPose.STANDING);
            this.setSwimming(false);
            return;
        }

        // kam plave
        Vec3d goal;
        LivingEntity t = this.getTarget();
        if (t != null && t.world == this.world) goal = t.getPos();
        else goal = new Vec3d(mc.getTargetX(), mc.getTargetY(), mc.getTargetZ());
        Vec3d dir = goal.subtract(this.getPos());
        Vec3d flat = new Vec3d(dir.x, 0, dir.z);
        if (flat.lengthSquared() < 0.25) return;

        this.setPose(EntityPose.SWIMMING);
        this.setSwimming(true);

        // hloubka: drží se zhruba 1 blok pod hladinou, ledaže je cíl níž
        BlockPos eye = new BlockPos(this.getX(), this.getEyeY(), this.getZ());
        boolean waterAboveHead = this.world.getFluidState(eye.up()).isIn(FluidTags.WATER);
        double vy;
        if (goal.y < this.getY() - 1.5) vy = -0.04;
        else if (goal.y > this.getY() + 1.5) vy = 0.05;
        else if (!this.isSubmergedInWater()) vy = -0.05;   // ponořit se
        else if (waterAboveHead && this.world.getFluidState(eye.up(2)).isIn(FluidTags.WATER)) vy = 0.03; // moc hluboko
        else vy = 0.012;                                    // držet hloubku

        // rychlost jako hráč: plavání pod vodou, sprint-plavání když jde po hráči nebo utíká
        boolean sprint = task == Task.HUNT || task == Task.FLEE || task == Task.PORTAL;
        run(sprint);
        double max = sprint ? 0.2 : 0.11;
        Vec3d v = this.getVelocity();
        Vec3d push = flat.normalize().multiply(0.035);
        double nx = v.x + push.x, nz = v.z + push.z;
        double hs = Math.sqrt(nx * nx + nz * nz);
        if (hs > max) { nx = nx / hs * max; nz = nz / hs * max; }
        this.setVelocity(nx, v.y * 0.85 + vy, nz);
        this.setYaw((float) (Math.atan2(flat.z, flat.x) * 180.0 / Math.PI) - 90f);
        this.bodyYaw = this.getYaw();
    }

    /** Při sprintu skáče jako hráč (sprint-jump je rychlejší). */
    private void sprintJump(ServerPlayerEntity runner) {
        if (!this.isSprinting() || !this.isOnGround() || this.isTouchingWater() || this.isInLava()) return;
        if (task != Task.HUNT && task != Task.FLEE && task != Task.PORTAL) return;
        if (task == Task.HUNT && runner != null && this.squaredDistanceTo(runner) < 36) return; // zblízka neskáče (kromě kritů)
        Vec3d v = this.getVelocity();
        if (v.x * v.x + v.z * v.z < 0.005) return; // stojí nebo se zasekl
        BlockPos head = this.getBlockPos().up(2);
        if (!this.world.getBlockState(head).getCollisionShape(this.world, head).isEmpty()) return; // nízký strop
        if (difficulty == ManhuntDifficulty.EASY && this.random.nextInt(3) != 0) return; // na Easy skáče míň
        this.getJumpControl().setActive();
    }

    /** Má utéct? Málo HP, hráč je blízko a hráč sám není skoro mrtvý. */
    private boolean shouldFlee(ServerPlayerEntity runner) {
        if (runner == null || runner.world != this.world) return false;
        float hp = this.getHealth() + this.getAbsorptionAmount();
        float limit = switch (difficulty) {
            case EASY -> 4f;
            case MEDIUM -> 6f;
            case HARD -> 7f;
            case EXTREME -> 8f;
        };
        if (hp > limit) return false;
        float runnerHp = runner.getHealth() + runner.getAbsorptionAmount();
        // hráč je na tom hůř -> risknout to a dorazit ho
        if (runnerHp <= 4f || runnerHp < hp - 2f) return false;
        return this.squaredDistanceTo(runner) < 24 * 24;
    }

    /** Útěk: sprintuje a skáče pryč, když je v bezpečí, sní se. Pak se vrátí do boje. */
    private void tickFlee(ServerPlayerEntity runner) {
        fleeTicks++;
        this.setTarget(null);
        if (runner == null || runner.world != this.world) {
            setTask(Task.IDLE);
            replanNow = true;
            return;
        }
        double d = this.distanceTo(runner);
        float hp = this.getHealth() + this.getAbsorptionAmount();
        // uzdravil se, nebo ho hráč dohnal a nemá kam -> zpátky do boje
        if (hp >= 14 || (d < 2.5 && fleeTicks > 40) || fleeTicks > 600) {
            setTask(Task.HUNT);
            return;
        }
        // dost daleko -> najíst se (jí i za chůze)
        if (d > 9 && this.getHealth() < this.getMaxHealth() - 4 && startEating()) return;
        Vec3d away = this.getPos().subtract(runner.getPos());
        away = new Vec3d(away.x, 0, away.z);
        if (away.lengthSquared() < 0.01) away = new Vec3d(this.random.nextDouble() - 0.5, 0, this.random.nextDouble() - 0.5);
        Vec3d goal = this.getPos().add(away.normalize().multiply(10));
        if (this.age % 10 == 0 || this.getNavigation().isIdle()) {
            BlockPos top = this.world.getTopPosition(net.minecraft.world.Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, new BlockPos(goal));
            if (!this.getNavigation().startMovingTo(goal.x, top.getY(), goal.z, 1.0)) {
                // přímo to nejde -> zkusí to bokem
                Vec3d side = new Vec3d(-away.z, 0, away.x).normalize().multiply(this.random.nextBoolean() ? 8 : -8);
                Vec3d g2 = this.getPos().add(side);
                this.getNavigation().startMovingTo(g2.x, this.getY(), g2.z, 1.0);
            }
        }
        run(d < 16 && !this.isTouchingWater());
        // štít při útěku, když je hráč těsně za ním
        if (d < 3.5 && shieldTicks == 0 && this.getOffHandStack().isOf(Items.SHIELD) && this.random.nextInt(4) == 0) {
            this.setCurrentHand(Hand.OFF_HAND);
            shieldTicks = 10;
        }
        handleObstacles(goal, true);
    }

    private void setTask(Task t) {
        if (t != task) {
            if (breakingPos != null) resetBreaking();
            pillaring = false;
            gatherTicks = 0;
        }
        task = t;
        if (t != Task.HUNT && t != Task.GATHER_ENTITY) this.setTarget(null);
    }

    /** Chůze nebo sprint (sprint jen když jde po hráči). */
    private void run(boolean sprint) {
        EntityAttributeInstance sp = this.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
        double v = sprint ? SPRINT_SPEED : WALK_SPEED;
        if (sp != null && sp.getBaseValue() != v) sp.setBaseValue(v);
        if (this.isSprinting() != sprint) this.setFlag(3, sprint); // jen animace sprintu, bez bonusu navíc
    }

    private String dimId() {
        return this.world.getRegistryKey().getValue().toString();
    }

    private void planTask(ServerWorld sw, ServerPlayerEntity runner) {
        boolean sameDim = runner != null && runner.world == this.world;
        double dist = sameDim ? this.distanceTo(runner) : Double.MAX_VALUE;

        // 1) najíst se
        if (this.getHealth() <= this.getMaxHealth() - 8 && dist > 5 && startEating()) return;

        // 2) položit postel = respawn point
        if (!hasBed && dist > 20 && this.world.getRegistryKey() == World.OVERWORLD
                && HunterKit.countTag(inventory, ItemTags.BEDS) > 0) {
            tryPlaceBed(sw);
        }

        // 3) hráč je blízko -> boj (ale přemýšlí: proti mnohem lépe vybavenému hráči nejde, pokud není rush)
        boolean outgeared = sameDim && runner.getArmor() >= this.getArmor() + 10 && !rush && dist > 8
                && this.getAttacker() != runner; // když ho hráč napadne, brání se

        if (task == Task.FLEE) return;
        if (sameDim && dist <= difficulty.engageRange && !outgeared) {
            setTask(Task.HUNT);
            return;
        }

        // 4) craftění
        if (dist > 16 && HunterKit.craftableSomething(this)) {
            startCrafting();
            if (craftTicks > 0) return;
        }

        // 4b) tým: sběrač craftí i pro parťáky, a kdo má něco navíc, hodí to tomu, kdo to nemá
        if (task == Task.GIVE && giveTarget != null && giveTarget.isAlive() && dist > 12) return;
        if (dist > 12) {
            for (HunterEntity mate : mates()) {
                if (!rush && dist > 16 && HunterKit.craftableForMate(this, mate)) {
                    craftMate = mate;
                    startCrafting();
                    if (craftTicks > 0) return;
                }
                if (findGift(mate) >= 0) {
                    giveTarget = mate;
                    setTask(Task.GIVE);
                    return;
                }
            }
        }

        // 5) vidí poblíž věci na zemi (třeba svoje po smrti) -> sebere je
        if (task == Task.LOOT && lootItem != null && lootItem.isAlive()) return;
        if (dist > 12) {
            ItemEntity seen = findVisibleItem();
            if (seen != null) {
                lootItem = seen;
                setTask(Task.LOOT);
                return;
            }
        }

        // 6) pokračovat v rozdělané práci
        if (task == Task.GATHER_BLOCK && (gatherPos != null || gatherKind == Kind.DIG)) return;
        if (task == Task.GATHER_ENTITY && gatherEntity != null && gatherEntity.isAlive()) return;

        // 7) najít další surovinu
        //    rush = jde hned po hráči a bere jen to, co má přímo po cestě
        //    jinak se nejdřív vybaví (aspoň kamenný meč a krumpáč)
        boolean geared = HunterKit.bestTier(inventory, SwordItem.class) >= 2 && HunterKit.bestTier(inventory, PickaxeItem.class) >= 2;
        boolean mustGear = !rush && !geared;
        if (scanCooldown <= 0 || mustGear) {
            scanCooldown = 4;
            if (findGatherTarget(rush ? 6 : difficulty.scanRadius)) return;
        } else {
            scanCooldown--;
        }

        // 8) lovit hráče
        if (sameDim) {
            setTask(Task.HUNT);
            return;
        }

        // 9) hráč je v jiné dimenzi -> jdi k portálu, kterým odešel
        BlockPos portal = runner != null ? ManhuntGame.portalFor(sw.getServer(), this.world.getRegistryKey()) : null;
        if (portal != null) {
            portalGoal = portal;
            setTask(Task.PORTAL);
            return;
        }
        setTask(Task.IDLE);
    }

    // ================================================================== boj

    private void tickHunt(ServerPlayerEntity runner) {
        if (runner == null || runner.world != this.world) {
            setTask(Task.IDLE);
            return;
        }
        if (this.getTarget() != runner) this.setTarget(runner);
        if (this.age % 20 == 0) holdWeapon();
        this.getLookControl().lookAt(runner, 30.0f, 30.0f);

        double dx = runner.getX() - getX();
        double dy = runner.getY() - getY();
        double dz = runner.getZ() - getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);

        handleObstacles(runner.getPos(), true);

        // kritické skoky (Hard+)
        if (difficulty.ordinal() >= ManhuntDifficulty.HARD.ordinal() && horiz < 2.8 && Math.abs(dy) < 1
                && this.isOnGround() && this.random.nextInt(10) == 0) {
            this.getJumpControl().setActive();
        }

        // přemýšlí v boji: úkroky do strany a po zásahu krok zpátky (jako hráč, co dělá W-tap)
        if (difficulty != ManhuntDifficulty.EASY && horiz < 3.5 && Math.abs(dy) < 1.5 && !this.isTouchingWater()) {
            if (backoffTicks > 0) {
                backoffTicks--;
                this.getMoveControl().strafeTo(-0.6f, strafeDir * 0.3f);
            } else {
                if (strafeTicks <= 0) {
                    strafeTicks = 10 + this.random.nextInt(25);
                    if (this.random.nextInt(3) != 0) strafeDir = -strafeDir;
                }
                strafeTicks--;
                if (horiz < 2.6) this.getMoveControl().strafeTo(0.4f, strafeDir * 0.55f);
            }
        }

        // štít, když se hráč napřáhne
        if (shieldTicks == 0 && horiz < 4 && runner.handSwinging && this.getOffHandStack().isOf(Items.SHIELD)) {
            float chance = switch (difficulty) {
                case EASY -> 0.1f;
                case MEDIUM -> 0.25f;
                case HARD -> 0.45f;
                case EXTREME -> 0.65f;
            };
            if (this.random.nextFloat() < chance) {
                this.setCurrentHand(Hand.OFF_HAND);
                shieldTicks = 14;
            }
        }
    }

    @Override
    public boolean tryAttack(Entity target) {
        boolean crit = this.fallDistance > 0.0f && !this.isOnGround() && !this.isTouchingWater();
        EntityAttributeInstance inst = this.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        double old = inst != null ? inst.getBaseValue() : 0;
        if (crit && inst != null) inst.setBaseValue(old + this.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) * 0.5);
        boolean hit = super.tryAttack(target);
        if (inst != null) inst.setBaseValue(old);
        if (hit && difficulty != ManhuntDifficulty.EASY && this.random.nextInt(3) != 0) backoffTicks = 3 + this.random.nextInt(4);
        if (hit && crit && this.world instanceof ServerWorld sw) {
            sw.spawnParticles(ParticleTypes.CRIT, target.getX(), target.getBodyY(0.5), target.getZ(), 10, 0.3, 0.3, 0.3, 0.1);
        }
        return hit;
    }

    // ================================================================== těžba surovin

    // ================================================================== tým

    private List<HunterEntity> mates() {
        return this.world.getEntitiesByClass(HunterEntity.class, this.getBoundingBox().expand(64, 32, 64),
                e -> e != this && e.isAlive() && !e.isCircling());
    }

    /** Najde v inventáři věc, kterou parťák potřebuje a já mám navíc. Vrací slot nebo -1. */
    private int findGift(HunterEntity mate) {
        SimpleInventory mi = mate.getInventory();
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack s = inventory.getStack(i);
            if (s.isEmpty()) continue;
            HunterKit.Recipe r = HunterKit.recipeFor(s.getItem());
            if (r != null && HunterKit.isSpare(this, i) && HunterKit.needs(mate, r)) return i;
            if (s.getItem() instanceof ArmorItem a) {
                EquipmentSlot slot = a.getSlotType();
                int mateProt = Math.max(HunterKit.protection(mate.getEquippedStack(slot)), HunterKit.bestArmorInInv(mi, slot));
                if (a.getProtection() > mateProt) return i;
            }
        }
        // jídlo a stavební bloky
        if (HunterKit.foodCount(mi) == 0 && HunterKit.foodCount(inventory) >= 4) {
            for (int i = 0; i < inventory.size(); i++) if (HunterKit.isGoodFood(inventory.getStack(i))) return i;
        }
        if (mate.difficulty.canBuild && mate.buildingBlockCount() < 8 && buildingBlockCount() >= 24) {
            for (int i = 0; i < inventory.size(); i++) if (isBuildingBlock(inventory.getStack(i).getItem())) return i;
        }
        return -1;
    }

    private void tickGive() {
        if (giveTarget == null || !giveTarget.isAlive() || giveTarget.world != this.world || ++gatherTicks > 1200) {
            giveTarget = null;
            setTask(Task.IDLE);
            replanNow = true;
            return;
        }
        double d = this.squaredDistanceTo(giveTarget);
        run(false);
        if (d > 12) {
            goTo(giveTarget.getPos());
            return;
        }
        this.getNavigation().stop();
        this.getLookControl().lookAt(giveTarget, 30f, 30f);
        int slot = findGift(giveTarget);
        if (slot >= 0) {
            ItemStack s = inventory.getStack(slot);
            int amount = s.getCount();
            if (HunterKit.isGoodFood(s) || isBuildingBlock(s.getItem())) amount = Math.max(1, s.getCount() / 2);
            throwTo(giveTarget, inventory.removeStack(slot, amount));
        }
        giveTarget = null;
        setTask(Task.IDLE);
        replanNow = true;
    }

    private void throwTo(HunterEntity mate, ItemStack stack) {
        if (stack.isEmpty()) return;
        ItemEntity ie = new ItemEntity(this.world, this.getX(), this.getEyeY() - 0.3, this.getZ(), stack);
        Vec3d dir = mate.getPos().subtract(this.getPos()).normalize().multiply(0.3);
        ie.setVelocity(dir.x, 0.25, dir.z);
        ie.setPickupDelay(10);
        ie.setThrower(this.getUuid());
        this.world.spawnEntity(ie);
        this.swingHand(Hand.MAIN_HAND);
    }

    private ItemEntity findVisibleItem() {
        ItemEntity best = null;
        double bd = Double.MAX_VALUE;
        for (ItemEntity it : this.world.getEntitiesByClass(ItemEntity.class, this.getBoundingBox().expand(12, 4, 12),
                e -> e.isAlive() && !this.getUuid().equals(e.getThrower()))) {
            double d = it.squaredDistanceTo(this);
            if (d < bd && this.canSee(it)) {
                bd = d;
                best = it;
            }
        }
        return best;
    }

    private boolean findGatherTarget(int r) {
        SimpleInventory inv = inventory;
        int pick = HunterKit.bestTier(inv, PickaxeItem.class);
        int sword = HunterKit.bestTier(inv, SwordItem.class);
        int axe = HunterKit.bestTier(inv, AxeItem.class);
        boolean overworld = this.world.getRegistryKey() == World.OVERWORLD;
        boolean hasShield = getOffHandStack().isOf(Items.SHIELD) || inv.count(Items.SHIELD) > 0;
        boolean hasBucket = inv.count(Items.BUCKET) + inv.count(Items.WATER_BUCKET) + inv.count(Items.POWDER_SNOW_BUCKET) > 0;

        int planksEq = HunterKit.countTag(inv, ItemTags.PLANKS) + 4 * HunterKit.countTag(inv, ItemTags.LOGS) + inv.count(Items.STICK) / 2;
        int woodTarget = 0;
        if (pick < 1) woodTarget += 5;
        if (sword < 1) woodTarget += 3;
        if (inv.count(Items.CRAFTING_TABLE) == 0) woodTarget += 4;
        if (pick < 3) woodTarget += 2;
        if (sword < 3) woodTarget += 1;
        if (axe < 2) woodTarget += 2;
        if (!hasShield) woodTarget += 6;
        if (!hasBed && overworld) woodTarget += 3;
        if (inv.count(Items.LADDER) < 3) woodTarget += 4;
        // sběrač (ne rush) těží i pro parťáky
        int team = rush ? 0 : mates().size();
        woodTarget += team * 10;
        boolean wantWood = planksEq < woodTarget;
        boolean essentialWood = wantWood && (pick < 1 || sword < 1);

        int cobble = HunterKit.countTag(inv, ItemTags.STONE_TOOL_MATERIALS);
        int stoneTools = (pick < 2 ? 3 : 0) + (sword < 2 ? 2 : 0) + (axe < 2 ? 3 : 0);
        boolean wantStone = pick >= 1 && (cobble < stoneTools || (difficulty.canBuild && buildingBlockCount() < 16));

        int ironNeed = 0;
        if (sword < 3) ironNeed += 2;
        if (pick < 3) ironNeed += 3;
        if (!hasShield) ironNeed += 1;
        if (!hasBucket) ironNeed += 3;
        if (armorProt(EquipmentSlot.CHEST) < 6) ironNeed += 8;
        if (armorProt(EquipmentSlot.LEGS) < 5) ironNeed += 7;
        if (armorProt(EquipmentSlot.HEAD) < 2) ironNeed += 5;
        if (armorProt(EquipmentSlot.FEET) < 2) ironNeed += 4;
        ironNeed += team * 14;
        boolean wantIron = pick >= 2 && inv.count(Items.IRON_INGOT) < ironNeed;

        int diaNeed = 0;
        if (sword < 4) diaNeed += 2;
        if (pick < 4) diaNeed += 3;
        if (armorProt(EquipmentSlot.CHEST) < 8) diaNeed += 8;
        if (armorProt(EquipmentSlot.LEGS) < 6) diaNeed += 7;
        if (diaNeed > 0) diaNeed += team * 5;
        boolean wantDiamond = pick >= 3 && inv.count(Items.DIAMOND) < diaNeed;

        int food = HunterKit.foodCount(inv);
        boolean wantFood = food < 4 + team * 4;
        boolean wantWool = overworld && !hasBed && HunterKit.countTag(inv, ItemTags.BEDS) == 0 && HunterKit.countTag(inv, ItemTags.WOOL) < 3;
        boolean wantWater = inv.count(Items.BUCKET) > 0 && inv.count(Items.WATER_BUCKET) + inv.count(Items.POWDER_SNOW_BUCKET) == 0;

        boolean wantGold = pick >= 3 && inv.count(Items.GOLD_INGOT) < 16;

        // zvířata (jídlo / vlna na postel)
        if ((wantFood || wantWool) && !essentialWood) {
            int ar = (rush && food == 0 && this.getHealth() < 12) ? difficulty.scanRadius : r;
            Box box = this.getBoundingBox().expand(ar, 8, ar);
            AnimalEntity best = null;
            double bd = Double.MAX_VALUE;
            for (AnimalEntity a : this.world.getEntitiesByClass(AnimalEntity.class, box, e -> e.isAlive() && !e.isBaby())) {
                boolean ok = (wantWool && a instanceof SheepEntity s && !s.isSheared())
                        || (wantFood && (a instanceof CowEntity || a instanceof PigEntity || a instanceof SheepEntity
                        || a instanceof ChickenEntity || a instanceof RabbitEntity));
                if (!ok) continue;
                double d = a.squaredDistanceTo(this);
                if (d < bd) {
                    bd = d;
                    best = a;
                }
            }
            if (best != null && (food == 0 || wantWool || !wantWood)) {
                gatherEntity = best;
                setTask(Task.GATHER_ENTITY);
                return true;
            }
        }

        if (!wantWood && !wantStone && !wantIron && !wantGold && !wantDiamond && !wantWater) return false;

        BlockPos c = this.getBlockPos();
        BlockPos wood = null, stone = null, iron = null, gold = null, diamond = null, water = null;
        double dWood = Double.MAX_VALUE, dStone = Double.MAX_VALUE, dIron = Double.MAX_VALUE, dGold = Double.MAX_VALUE, dDia = Double.MAX_VALUE, dWater = Double.MAX_VALUE;
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                if (!this.world.isChunkLoaded((c.getX() + x) >> 4, (c.getZ() + z) >> 4)) continue;
                for (int y = -8; y <= 10; y++) {
                    m.set(c.getX() + x, c.getY() + y, c.getZ() + z);
                    if (this.world.isOutOfHeightLimit(m) || blacklist.contains(m.asLong())) continue;
                    BlockState s = this.world.getBlockState(m);
                    double d = x * x + y * y * 2 + z * z;
                    if (wantWood && d < dWood && s.isIn(BlockTags.LOGS)) {
                        dWood = d; wood = m.toImmutable();
                    } else if (wantStone && d < dStone && isStoneMaterial(s) && isExposed(m)) {
                        dStone = d; stone = m.toImmutable();
                    } else if (wantIron && d < dIron && s.isIn(BlockTags.IRON_ORES) && isExposed(m)) {
                        dIron = d; iron = m.toImmutable();
                    } else if (wantGold && d < dGold && s.isIn(BlockTags.GOLD_ORES) && isExposed(m)) {
                        dGold = d; gold = m.toImmutable();
                    } else if (wantDiamond && d < dDia && s.isIn(BlockTags.DIAMOND_ORES) && isExposed(m)) {
                        dDia = d; diamond = m.toImmutable();
                    } else if (wantWater && d < dWater && (isWaterSource(m) || s.isOf(Blocks.POWDER_SNOW))) {
                        dWater = d; water = m.toImmutable();
                    }
                }
            }
        }

        if (essentialWood && wood != null) return startGather(wood, Kind.WOOD);
        if (wantStone && stone != null) return startGather(stone, Kind.STONE);
        if (wantIron && iron != null) return startGather(iron, Kind.IRON);
        if (wantWood && wood != null) return startGather(wood, Kind.WOOD);
        if (wantDiamond && diamond != null) return startGather(diamond, Kind.DIAMOND);
        if (wantGold && gold != null && dGold < 144) return startGather(gold, Kind.GOLD);
        if (wantWater && water != null) return startGather(water, Kind.WATER);

        // žádný kámen na povrchu -> kopej schody dolů
        if (!rush && wantStone && cobble < stoneTools && this.getY() > this.world.getBottomY() + 12) {
            gatherKind = Kind.DIG;
            gatherPos = null;
            if (digDir == null) digDir = Direction.Type.HORIZONTAL.random(this.random);
            setTask(Task.GATHER_BLOCK);
            return true;
        }
        return false;
    }

    private boolean startGather(BlockPos pos, Kind kind) {
        gatherPos = pos;
        gatherKind = kind;
        setTask(Task.GATHER_BLOCK);
        gatherTicks = 0;
        return true;
    }

    private int armorProt(EquipmentSlot slot) {
        return Math.max(HunterKit.protection(getEquippedStack(slot)), HunterKit.bestArmorInInv(inventory, slot));
    }

    private static boolean isStoneMaterial(BlockState s) {
        return s.isOf(Blocks.STONE) || s.isOf(Blocks.COBBLESTONE) || s.isOf(Blocks.DEEPSLATE)
                || s.isOf(Blocks.COBBLED_DEEPSLATE) || s.isOf(Blocks.BLACKSTONE);
    }

    private boolean isExposed(BlockPos p) {
        for (Direction d : Direction.values()) {
            if (this.world.getBlockState(p.offset(d)).isAir()) return true;
        }
        return false;
    }

    private boolean isWaterSource(BlockPos p) {
        FluidState f = this.world.getFluidState(p);
        return f.isStill() && f.isIn(FluidTags.WATER);
    }

    private void tickGatherBlock() {
        run(false);
        if (gatherKind == Kind.DIG) {
            tickDig();
            return;
        }
        if (gatherPos == null) {
            setTask(Task.IDLE);
            replanNow = true;
            return;
        }
        BlockState s = this.world.getBlockState(gatherPos);
        boolean valid = switch (gatherKind) {
            case WOOD -> s.isIn(BlockTags.LOGS);
            case STONE -> isStoneMaterial(s);
            case IRON -> s.isIn(BlockTags.IRON_ORES);
            case GOLD -> s.isIn(BlockTags.GOLD_ORES);
            case DIAMOND -> s.isIn(BlockTags.DIAMOND_ORES);
            case WATER -> isWaterSource(gatherPos) || s.isOf(Blocks.POWDER_SNOW);
            default -> false;
        };
        if (!valid) {
            finishGather();
            return;
        }
        if (++gatherTicks > 900) { // nedostal se tam za 45 s
            blacklist.add(gatherPos.asLong());
            finishGather();
            return;
        }
        Vec3d center = Vec3d.ofCenter(gatherPos);
        if (center.squaredDistanceTo(this.getEyePos()) <= 20.25) {
            this.getNavigation().stop();
            this.getLookControl().lookAt(center.x, center.y, center.z);
            if (gatherKind == Kind.WATER) {
                fillBucket(gatherPos, s);
                finishGather();
                return;
            }
            if (tickMine(gatherPos, 1)) finishGather();
        } else {
            goTo(center);
        }
    }

    private void finishGather() {
        gatherPos = null;
        gatherKind = Kind.NONE;
        resetBreaking();
        scanCooldown = 0;
        setTask(Task.IDLE);
        replanNow = true;
    }

    private void fillBucket(BlockPos pos, BlockState s) {
        if (!removeOne(Items.BUCKET)) return;
        if (s.isOf(Blocks.POWDER_SNOW)) {
            this.world.setBlockState(pos, Blocks.AIR.getDefaultState());
            addToInventory(new ItemStack(Items.POWDER_SNOW_BUCKET));
            this.world.playSound(null, pos, SoundEvents.ITEM_BUCKET_FILL_POWDER_SNOW, SoundCategory.BLOCKS, 1f, 1f);
        } else {
            addToInventory(new ItemStack(Items.WATER_BUCKET));
            this.world.playSound(null, pos, SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1f, 1f);
        }
        this.swingHand(Hand.MAIN_HAND);
    }

    private boolean removeOne(Item item) {
        if (inventory.count(item) <= 0) return false;
        inventory.removeItem(item, 1);
        return true;
    }

    /** Kopání schodů dolů, dokud nenajde kámen. */
    private void tickDig() {
        int cobble = HunterKit.countTag(inventory, ItemTags.STONE_TOOL_MATERIALS);
        if (cobble >= 8 || HunterKit.bestTier(inventory, PickaxeItem.class) < 1
                || this.getY() <= this.world.getBottomY() + 10 || ++gatherTicks > 1200) {
            finishGather();
            return;
        }
        if (breakingPos != null && breakMode == 1) {
            tickMine(breakingPos, 1);
            return;
        }
        BlockPos f = this.getBlockPos().offset(digDir);
        BlockPos[] candidates = {f.up(), f, f.down()};
        for (BlockPos p : candidates) {
            BlockState s = this.world.getBlockState(p);
            if (s.getCollisionShape(this.world, p).isEmpty()) continue;
            if (!canBreakSafely(s, p) || touchesLava(p)) {
                digDir = digDir.rotateYClockwise();
                return;
            }
            tickMine(p, 1);
            return;
        }
        BlockPos down = f.down();
        this.getMoveControl().moveTo(down.getX() + 0.5, down.getY(), down.getZ() + 0.5, 1.0);
    }

    private boolean touchesLava(BlockPos p) {
        for (Direction d : Direction.values()) {
            if (this.world.getFluidState(p.offset(d)).isIn(FluidTags.LAVA)) return true;
        }
        return false;
    }

    private void tickGatherEntity() {
        if (gatherEntity == null || !gatherEntity.isAlive() || gatherEntity.world != this.world
                || gatherEntity.squaredDistanceTo(this) > Math.pow(difficulty.scanRadius + 10, 2) || ++gatherTicks > 900) {
            gatherEntity = null;
            setTask(Task.IDLE);
            replanNow = true;
            return;
        }
        if (this.getTarget() != gatherEntity) this.setTarget(gatherEntity);
        if (this.age % 20 == 0) holdWeapon();
        run(false);
        handleObstacles(gatherEntity.getPos(), true);
    }

    private void tickLoot() {
        if (lootItem == null || !lootItem.isAlive() || lootItem.world != this.world || ++gatherTicks > 300) {
            lootItem = null;
            setTask(Task.IDLE);
            replanNow = true;
            return;
        }
        Vec3d c = lootItem.getPos();
        double d = c.squaredDistanceTo(this.getPos());
        run(false);
        if (d < 4) this.getMoveControl().moveTo(c.x, c.y, c.z, 1.0);
        else goTo(c);
    }

    private void tickPortalTask() {
        if (portalGoal == null) {
            setTask(Task.IDLE);
            return;
        }
        Vec3d c = Vec3d.ofBottomCenter(portalGoal);
        double d = c.squaredDistanceTo(this.getPos());
        run(d > 9);
        if (d < 4) {
            this.getMoveControl().moveTo(c.x, c.y, c.z, 1.0); // vlez přímo do portálu
        } else {
            goTo(c);
        }
    }

    // ================================================================== těžení bloků

    /** Těží blok jako hráč (správný nástroj, správná rychlost). Vrací true, když je hotovo. */
    private boolean tickMine(BlockPos pos, int mode) {
        BlockState state = this.world.getBlockState(pos);
        if (state.isAir() || state.getCollisionShape(this.world, pos).isEmpty() && !state.isIn(BlockTags.LOGS)) {
            resetBreaking();
            return true;
        }
        if (breakingPos == null || !breakingPos.equals(pos)) {
            resetBreaking();
            breakingPos = pos.toImmutable();
            breakMode = mode;
            ItemStack tool = HunterKit.bestToolFor(inventory, state);
            holdItem(tool);
            breakTotal = mineTicks(state, pos, tool);
            breakProgress = 0;
        }
        this.getNavigation().stop();
        Vec3d c = Vec3d.ofCenter(pos);
        this.getLookControl().lookAt(c.x, c.y, c.z);
        breakProgress += 1.0f / breakTotal;
        if (this.age % 5 == 0) this.swingHand(Hand.MAIN_HAND);
        int stage = Math.min(9, (int) (breakProgress * 10));
        if (stage != lastBreakStage) {
            this.world.setBlockBreakingInfo(this.getId(), pos, stage);
            lastBreakStage = stage;
        }
        if (breakProgress >= 1.0f) {
            harvest(pos, state, this.getMainHandStack());
            resetBreaking();
            stuckTicks = 0;
            return true;
        }
        return false;
    }

    private int mineTicks(BlockState state, BlockPos pos, ItemStack tool) {
        float h = state.getHardness(this.world, pos);
        if (h < 0) return Integer.MAX_VALUE / 2;
        if (h == 0) return 1;
        float speed = tool.isEmpty() ? 1.0f : tool.getMiningSpeedMultiplier(state);
        boolean harvest = !state.isToolRequired() || (!tool.isEmpty() && tool.isSuitableFor(state));
        double perTick = speed / h / (harvest ? 30.0 : 100.0);
        return Math.max(1, (int) Math.ceil(1.0 / perTick * difficulty.mineTimeMul));
    }

    /** Vytěží blok; u stromů a rud celou žílu (vein miner) a věci rovnou do inventáře. */
    private void harvest(BlockPos pos, BlockState state, ItemStack tool) {
        if (!(this.world instanceof ServerWorld sw)) return;
        boolean drops = !state.isToolRequired() || (!tool.isEmpty() && tool.isSuitableFor(state));
        List<BlockPos> blocks = isVeinBlock(state) ? vein(pos, state.getBlock()) : List.of(pos);
        for (BlockPos p : blocks) {
            BlockState s = sw.getBlockState(p);
            if (drops) {
                for (ItemStack drop : Block.getDroppedStacks(s, sw, p, sw.getBlockEntity(p), this, tool)) {
                    addToInventory(drop);
                }
            }
            sw.breakBlock(p, false, this);
        }
    }

    private static boolean isVeinBlock(BlockState s) {
        return s.isIn(BlockTags.LOGS) || s.isIn(BlockTags.COAL_ORES) || s.isIn(BlockTags.IRON_ORES)
                || s.isIn(BlockTags.GOLD_ORES) || s.isIn(BlockTags.DIAMOND_ORES) || s.isIn(BlockTags.COPPER_ORES)
                || s.isIn(BlockTags.REDSTONE_ORES) || s.isIn(BlockTags.LAPIS_ORES) || s.isIn(BlockTags.EMERALD_ORES);
    }

    private List<BlockPos> vein(BlockPos start, Block block) {
        List<BlockPos> out = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start.asLong());
        while (!queue.isEmpty() && out.size() < 64) {
            BlockPos p = queue.poll();
            out.add(p);
            for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
                BlockPos n = p.add(x, y, z);
                if (seen.contains(n.asLong()) || n.getSquaredDistance(start) > 100) continue;
                seen.add(n.asLong());
                if (this.world.getBlockState(n).isOf(block)) queue.add(n);
            }
        }
        return out;
    }

    private boolean canBreakSafely(BlockState state, BlockPos pos) {
        float h = state.getHardness(this.world, pos);
        return h >= 0 && h <= 5.0f && !state.hasBlockEntity() && state.getFluidState().isEmpty();
    }

    private void resetBreaking() {
        if (breakingPos != null) this.world.setBlockBreakingInfo(this.getId(), breakingPos, -1);
        breakingPos = null;
        breakMode = 0;
        breakProgress = 0;
        lastBreakStage = -1;
    }

    // ================================================================== pohyb, mosty, pilíře, tunely

    private void goTo(Vec3d goal) {
        if (this.age % 10 == 0) this.getNavigation().startMovingTo(goal.x, goal.y, goal.z, 1.0);
        handleObstacles(goal, true);
    }

    private void handleObstacles(Vec3d goal, boolean directMove) {
        double dx = goal.x - getX();
        double dy = goal.y - getY();
        double dz = goal.z - getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);

        if (this.age % 10 == 0) {
            Vec3d now = this.getPos();
            if (lastPos != null && now.squaredDistanceTo(lastPos) < 0.3 && horiz > 1.8) stuckTicks += 10;
            else stuckTicks = 0;
            lastPos = now;
        }

        if (pillaring) {
            tickPillar();
            return;
        }

        if (breakMode == 2 && breakingPos != null) {
            tickMine(breakingPos, 2);
            return;
        }

        Path path = this.getNavigation().getCurrentPath();
        boolean noFullPath = path == null || !path.reachesTarget();
        boolean idle = this.getNavigation().isIdle();
        boolean canBuild = difficulty.canBuild && buildingBlockCount() > 0;

        if (canBuild && buildCooldown <= 0 && this.isOnGround() && dy > 2.5 && horiz < 2.5
                && isPassable(this.getBlockPos().up(2))) {
            startPillar();
            return;
        }

        if (difficulty.canTunnel && breakingPos == null) {
            BlockPos cand = tunnelCandidate(dx, dy, dz, horiz);
            if (cand != null) {
                tickMine(cand, 2);
                return;
            }
        }

        if (canBuild && buildCooldown <= 0 && this.isOnGround() && horiz > 1.5 && dy > -3 && noFullPath) {
            tryBridge(dx, dz);
        }

        if (directMove && idle && horiz > 1.2) {
            this.getMoveControl().moveTo(goal.x, goal.y, goal.z, 1.0);
            if (stuckTicks >= 20 && this.isOnGround()) this.getJumpControl().setActive();
        }
        run((task == Task.HUNT || task == Task.PORTAL) && horiz > 2.5 && !this.isTouchingWater());
    }

    private Direction facingTo(double dx, double dz) {
        return Direction.getFacing((float) dx, 0.0f, (float) dz);
    }

    private BlockPos tunnelCandidate(double dx, double dy, double dz, double horiz) {
        BlockPos feet = this.getBlockPos();
        if (dy > 2.5 && horiz < 2.5) return firstBreakable(feet.up(2));
        if (dy < -2.5 && horiz < 1.5) return firstBreakable(feet.down());
        if (stuckTicks < 20) return null;
        BlockPos front = feet.offset(facingTo(dx, dz));
        if (dy > 0.8) return firstBreakable(feet.up(2), front.up(2), front.up());
        if (dy < -0.8) return firstBreakable(front.up(), front, front.down());
        return firstBreakable(front.up(), front);
    }

    private BlockPos firstBreakable(BlockPos... positions) {
        for (BlockPos p : positions) {
            BlockState s = this.world.getBlockState(p);
            if (s.getCollisionShape(this.world, p).isEmpty()) continue;
            return canBreakSafely(s, p) && !touchesLava(p) ? p : null;
        }
        return null;
    }

    private boolean isPassable(BlockPos p) {
        return this.world.getBlockState(p).getCollisionShape(this.world, p).isEmpty();
    }

    private boolean isGap(BlockPos p) {
        return this.world.getBlockState(p).getMaterial().isReplaceable();
    }

    private static boolean isBuildingBlock(Item i) {
        return i == Items.COBBLESTONE || i == Items.COBBLED_DEEPSLATE || i == Items.DIRT || i == Items.NETHERRACK
                || i == Items.STONE || i == Items.ANDESITE || i == Items.DIORITE || i == Items.GRANITE
                || i == Items.BLACKSTONE || i == Items.END_STONE || i == Items.TUFF || i == Items.SANDSTONE;
    }

    private int buildingBlockCount() {
        int n = 0;
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack s = inventory.getStack(i);
            if (isBuildingBlock(s.getItem())) n += s.getCount();
        }
        return n;
    }

    /** Vezme 1 stavební blok z inventáře (nejdřív hlínu, kámen si šetří na nástroje). */
    private BlockState takeBuildingBlock() {
        int pickTier = HunterKit.bestTier(inventory, PickaxeItem.class);
        int best = -1;
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack s = inventory.getStack(i);
            if (!isBuildingBlock(s.getItem())) continue;
            if (best == -1 || s.isOf(Items.DIRT) || s.isOf(Items.NETHERRACK)) best = i;
        }
        if (best == -1) return null;
        ItemStack s = inventory.getStack(best);
        // pokud ještě nemá kamenné nástroje, kámen nestaví
        if (pickTier < 2 && s.isIn(ItemTags.STONE_TOOL_MATERIALS) && HunterKit.countTag(inventory, ItemTags.STONE_TOOL_MATERIALS) <= 8) {
            return null;
        }
        Block block = ((BlockItem) s.getItem()).getBlock();
        s.decrement(1);
        if (s.isEmpty()) inventory.setStack(best, ItemStack.EMPTY);
        return block.getDefaultState();
    }

    private boolean placeFromInventory(BlockPos p) {
        BlockState st = takeBuildingBlock();
        if (st == null) return false;
        this.world.setBlockState(p, st);
        this.world.playSound(null, p, st.getSoundGroup().getPlaceSound(), SoundCategory.BLOCKS, 1.0f, 0.9f);
        this.swingHand(Hand.MAIN_HAND);
        return true;
    }

    private void tryBridge(double dx, double dz) {
        BlockPos front = this.getBlockPos().offset(facingTo(dx, dz));
        BlockPos floor = front.down();
        if (isPassable(front) && isPassable(front.up()) && isGap(floor) && isGap(floor.down())) {
            if (placeFromInventory(floor)) buildCooldown = difficulty == ManhuntDifficulty.EXTREME ? 3 : 6;
        }
    }

    private void startPillar() {
        pillaring = true;
        pillarTimer = 0;
        BlockPos f = this.getBlockPos();
        pillarBaseY = f.getY();
        this.getNavigation().stop();
        this.setPosition(f.getX() + 0.5, this.getY(), f.getZ() + 0.5);
        this.setVelocity(0, this.getVelocity().y, 0);
        this.jump();
    }

    private void tickPillar() {
        pillarTimer++;
        this.setVelocity(0, this.getVelocity().y, 0);
        BlockPos base = new BlockPos(MathHelper.floor(this.getX()), pillarBaseY, MathHelper.floor(this.getZ()));
        if (this.getY() >= pillarBaseY + 1.0 && isGap(base)) {
            placeFromInventory(base);
            pillaring = false;
            buildCooldown = 3;
            return;
        }
        if (pillarTimer > 25) pillaring = false;
    }

    // ================================================================== MLG (voda, sníh, seno, žebřík, postel)

    private void tickClutch() {
        if (clutchTimer > 0 && --clutchTimer == 0) pickUpClutch();
        if (this.isOnGround() || this.isTouchingWater()) clutchTried = false;

        // padá z výšky -> zkus MLG
        if (!clutchTried && clutchPos == null && !this.isOnGround() && this.fallDistance > 4.5f && this.getVelocity().y < -0.4) {
            for (int i = 1; i <= 3; i++) {
                BlockPos below = this.getBlockPos().down(i);
                if (!this.world.getBlockState(below).getCollisionShape(this.world, below).isEmpty()) {
                    clutchTried = true;
                    attemptClutch(below.up());
                    break;
                }
            }
        }

        // hoří nebo je v lávě -> vylij vodu
        if (clutchPos == null && (this.isInLava() || (this.isOnFire() && !this.isTouchingWater()))
                && inventory.count(Items.WATER_BUCKET) > 0) {
            BlockPos p = this.getBlockPos();
            BlockState s = this.world.getBlockState(p);
            if (s.isAir() || s.getFluidState().isIn(FluidTags.LAVA)) {
                inventory.removeItem(Items.WATER_BUCKET, 1);
                inventory.addStack(new ItemStack(Items.BUCKET));
                this.world.setBlockState(p, Blocks.WATER.getDefaultState());
                this.world.playSound(null, p, SoundEvents.ITEM_BUCKET_EMPTY, SoundCategory.BLOCKS, 1f, 1f);
                clutchPos = p;
                clutchReturn = Items.WATER_BUCKET;
                clutchTimer = 20;
            }
        }
    }

    private void attemptClutch(BlockPos place) {
        if (!this.world.getBlockState(place).isAir()) return;
        float chance = switch (difficulty) {
            case EASY -> 0.3f;
            case MEDIUM -> 0.5f;
            case HARD -> 0.7f;
            case EXTREME -> 0.85f;
        };
        boolean hasSomething = inventory.count(Items.WATER_BUCKET) > 0 || inventory.count(Items.POWDER_SNOW_BUCKET) > 0
                || inventory.count(Items.HAY_BLOCK) > 0 || inventory.count(Items.LADDER) > 0
                || HunterKit.countTag(inventory, ItemTags.BEDS) > 0;
        if (!hasSomething) return;
        this.swingHand(Hand.MAIN_HAND);
        if (this.random.nextFloat() > chance) return; // netrefil to :)

        if (inventory.count(Items.WATER_BUCKET) > 0) {
            inventory.removeItem(Items.WATER_BUCKET, 1);
            inventory.addStack(new ItemStack(Items.BUCKET));
            this.world.setBlockState(place, Blocks.WATER.getDefaultState());
            this.world.playSound(null, place, SoundEvents.ITEM_BUCKET_EMPTY, SoundCategory.BLOCKS, 1f, 1f);
            clutchReturn = Items.WATER_BUCKET;
        } else if (inventory.count(Items.POWDER_SNOW_BUCKET) > 0) {
            inventory.removeItem(Items.POWDER_SNOW_BUCKET, 1);
            inventory.addStack(new ItemStack(Items.BUCKET));
            this.world.setBlockState(place, Blocks.POWDER_SNOW.getDefaultState());
            this.world.playSound(null, place, SoundEvents.ITEM_BUCKET_EMPTY_POWDER_SNOW, SoundCategory.BLOCKS, 1f, 1f);
            clutchReturn = Items.POWDER_SNOW_BUCKET;
        } else if (inventory.count(Items.HAY_BLOCK) > 0) {
            inventory.removeItem(Items.HAY_BLOCK, 1);
            this.world.setBlockState(place, Blocks.HAY_BLOCK.getDefaultState());
            clutchReturn = Items.HAY_BLOCK;
        } else if (inventory.count(Items.LADDER) > 0) {
            Direction wall = null;
            for (Direction d : Direction.Type.HORIZONTAL) {
                BlockPos w = place.offset(d);
                if (this.world.getBlockState(w).isSideSolidFullSquare(this.world, w, d.getOpposite())) {
                    wall = d;
                    break;
                }
            }
            if (wall == null) return;
            inventory.removeItem(Items.LADDER, 1);
            this.world.setBlockState(place, Blocks.LADDER.getDefaultState().with(LadderBlock.FACING, wall.getOpposite()));
            clutchReturn = Items.LADDER;
        } else {
            // postel (snižuje pád na polovinu) - jen když se vejde
            for (Direction d : Direction.Type.HORIZONTAL) {
                BlockPos head = place.offset(d);
                if (!this.world.getBlockState(head).isAir()) continue;
                int idx = -1;
                for (int i = 0; i < inventory.size(); i++) if (inventory.getStack(i).isIn(ItemTags.BEDS)) { idx = i; break; }
                if (idx < 0) return;
                ItemStack bed = inventory.getStack(idx);
                Block bedBlock = ((BlockItem) bed.getItem()).getBlock();
                clutchReturn = bed.getItem();
                bed.decrement(1);
                if (bed.isEmpty()) inventory.setStack(idx, ItemStack.EMPTY);
                this.world.setBlockState(place, bedBlock.getDefaultState().with(BedBlock.FACING, d).with(BedBlock.PART, BedPart.FOOT));
                this.world.setBlockState(head, bedBlock.getDefaultState().with(BedBlock.FACING, d).with(BedBlock.PART, BedPart.HEAD));
                break;
            }
            if (clutchReturn == null) return;
        }
        this.world.playSound(null, place, SoundEvents.BLOCK_WOOL_PLACE, SoundCategory.BLOCKS, 0.6f, 1f);
        clutchPos = place;
        clutchTimer = 30;
    }

    private void pickUpClutch() {
        if (clutchPos == null) return;
        BlockState s = this.world.getBlockState(clutchPos);
        boolean back = false;
        if (clutchReturn == Items.WATER_BUCKET && isWaterSource(clutchPos)) {
            this.world.setBlockState(clutchPos, Blocks.AIR.getDefaultState());
            back = true;
        } else if (clutchReturn == Items.POWDER_SNOW_BUCKET && s.isOf(Blocks.POWDER_SNOW)) {
            this.world.setBlockState(clutchPos, Blocks.AIR.getDefaultState());
            back = true;
        } else if ((clutchReturn == Items.HAY_BLOCK && s.isOf(Blocks.HAY_BLOCK))
                || (clutchReturn == Items.LADDER && s.isOf(Blocks.LADDER))
                || (clutchReturn != null && s.getBlock() instanceof BedBlock)) {
            this.world.breakBlock(clutchPos, false, this);
            addToInventory(new ItemStack(clutchReturn));
            clutchPos = null;
            clutchReturn = null;
            return;
        }
        if (back) {
            if (inventory.count(Items.BUCKET) > 0) inventory.removeItem(Items.BUCKET, 1);
            addToInventory(new ItemStack(clutchReturn));
            this.world.playSound(null, clutchPos, SoundEvents.ITEM_BUCKET_FILL, SoundCategory.BLOCKS, 1f, 1f);
        }
        clutchPos = null;
        clutchReturn = null;
    }

    // ================================================================== crafting, jídlo, postel, výbava

    private void startCrafting() {
        if (inventory.count(Items.CRAFTING_TABLE) == 0) {
            HunterKit.ensurePlanks(inventory, 4);
            if (!HunterKit.removeTag(inventory, ItemTags.PLANKS, 4)) return;
            inventory.addStack(new ItemStack(Items.CRAFTING_TABLE));
        }
        tablePos = null;
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos p = this.getBlockPos().offset(d);
            BlockPos below = p.down();
            if (this.world.getBlockState(p).isAir()
                    && this.world.getBlockState(below).isSideSolidFullSquare(this.world, below, Direction.UP)) {
                inventory.removeItem(Items.CRAFTING_TABLE, 1);
                this.world.setBlockState(p, Blocks.CRAFTING_TABLE.getDefaultState());
                this.world.playSound(null, p, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1f, 1f);
                tablePos = p;
                break;
            }
        }
        this.getNavigation().stop();
        this.setTarget(null);
        craftTicks = 30;
    }

    private void tickCrafting() {
        craftTicks--;
        this.getNavigation().stop();
        if (tablePos != null) {
            Vec3d c = Vec3d.ofCenter(tablePos);
            this.getLookControl().lookAt(c.x, c.y, c.z);
        }
        if (craftTicks % 6 == 0) this.swingHand(Hand.MAIN_HAND);
        if (craftTicks == 15) {
            int n = 0;
            while (n++ < 20 && HunterKit.craftOne(this)) { /* craftí vše, co potřebuje */ }
            if (craftMate != null && craftMate.isAlive()) {
                n = 0;
                while (n++ < 10 && HunterKit.craftForMate(this, craftMate)) { /* a něco pro parťáka */ }
            }
            craftMate = null;
        }
        if (craftTicks <= 0) {
            if (tablePos != null && this.world.getBlockState(tablePos).isOf(Blocks.CRAFTING_TABLE)) {
                this.world.breakBlock(tablePos, false, this);
                inventory.addStack(new ItemStack(Items.CRAFTING_TABLE)); // vezme si stůl s sebou
            }
            tablePos = null;
            equipBestGear();
            holdWeapon();
            replanNow = true;
        }
    }

    private boolean startEating() {
        int best = -1;
        int bestHunger = 0;
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack s = inventory.getStack(i);
            if (!HunterKit.isGoodFood(s) || s.getItem().getFoodComponent() == null) continue;
            int h = s.getItem().getFoodComponent().getHunger();
            if (s.isOf(Items.GOLDEN_APPLE)) h = this.getHealth() <= 8 ? 100 : 0;
            if (h > bestHunger) {
                bestHunger = h;
                best = i;
            }
        }
        if (best < 0) return false;
        eatingStack = inventory.getStack(best).copy();
        eatingStack.setCount(1);
        holdItem(eatingStack);
        eatTicks = 32;
        this.getNavigation().stop();
        return true;
    }

    private void tickEating(ServerPlayerEntity runner) {
        eatTicks--;
        run(false);
        if (task == Task.FLEE && runner != null && runner.world == this.world) {
            // při jídle jde pomalu dál od hráče, jako hráč
            Vec3d away = this.getPos().subtract(runner.getPos());
            away = new Vec3d(away.x, 0, away.z);
            if (away.lengthSquared() > 0.01) {
                Vec3d g = this.getPos().add(away.normalize().multiply(3));
                this.getMoveControl().moveTo(g.x, this.getY(), g.z, 0.35);
            }
        } else {
            this.getNavigation().stop();
        }
        if (eatTicks % 4 == 0) {
            this.playSound(SoundEvents.ENTITY_GENERIC_EAT, 0.5f, 0.9f + this.random.nextFloat() * 0.2f);
        }
        if (eatTicks <= 0) {
            if (!eatingStack.isEmpty() && inventory.count(eatingStack.getItem()) > 0) {
                inventory.removeItem(eatingStack.getItem(), 1);
                int hunger = eatingStack.getItem().getFoodComponent() != null ? eatingStack.getItem().getFoodComponent().getHunger() : 2;
                this.heal(Math.max(2, hunger));
                if (eatingStack.isOf(Items.GOLDEN_APPLE)) {
                    this.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 100, 1));
                    this.addStatusEffect(new StatusEffectInstance(StatusEffects.ABSORPTION, 2400, 0));
                }
                this.playSound(SoundEvents.ENTITY_PLAYER_BURP, 0.5f, 1.0f);
            }
            eatingStack = ItemStack.EMPTY;
            holdWeapon();
            replanNow = true;
        }
    }

    private void tryPlaceBed(ServerWorld sw) {
        int idx = -1;
        for (int i = 0; i < inventory.size(); i++) {
            if (inventory.getStack(i).isIn(ItemTags.BEDS)) { idx = i; break; }
        }
        if (idx < 0 || !this.isOnGround()) return;
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos foot = this.getBlockPos().offset(d);
            BlockPos head = foot.offset(d);
            if (!isGap(foot) || !isGap(head) || !this.world.getFluidState(foot).isEmpty() || !this.world.getFluidState(head).isEmpty()) continue;
            if (!this.world.getBlockState(foot.down()).isSideSolidFullSquare(this.world, foot.down(), Direction.UP)) continue;
            if (!this.world.getBlockState(head.down()).isSideSolidFullSquare(this.world, head.down(), Direction.UP)) continue;
            ItemStack bed = inventory.getStack(idx);
            Block bedBlock = ((BlockItem) bed.getItem()).getBlock();
            bed.decrement(1);
            if (bed.isEmpty()) inventory.setStack(idx, ItemStack.EMPTY);
            this.world.setBlockState(foot, bedBlock.getDefaultState().with(BedBlock.FACING, d).with(BedBlock.PART, BedPart.FOOT));
            this.world.setBlockState(head, bedBlock.getDefaultState().with(BedBlock.FACING, d).with(BedBlock.PART, BedPart.HEAD));
            this.world.playSound(null, foot, SoundEvents.BLOCK_WOOL_PLACE, SoundCategory.BLOCKS, 1f, 1f);
            this.swingHand(Hand.MAIN_HAND);
            hasBed = true;
            ManhuntGame.onHunterBedPlaced(sw, this, foot);
            return;
        }
    }

    /** Nasadí si nejlepší zbroj a štít z inventáře. */
    private void equipBestGear() {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            int cur = HunterKit.protection(getEquippedStack(slot));
            int bestIdx = -1;
            int bestProt = cur;
            for (int i = 0; i < inventory.size(); i++) {
                ItemStack s = inventory.getStack(i);
                if (s.getItem() instanceof ArmorItem a && a.getSlotType() == slot && a.getProtection() > bestProt) {
                    bestProt = a.getProtection();
                    bestIdx = i;
                }
            }
            if (bestIdx >= 0) {
                ItemStack newArmor = inventory.removeStack(bestIdx);
                ItemStack old = getEquippedStack(slot);
                if (!old.isEmpty()) addToInventory(old);
                equipStack(slot, newArmor);
            }
        }
        if (!getOffHandStack().isOf(Items.SHIELD)) {
            for (int i = 0; i < inventory.size(); i++) {
                if (inventory.getStack(i).isOf(Items.SHIELD)) {
                    equipStack(EquipmentSlot.OFFHAND, inventory.removeStack(i));
                    break;
                }
            }
        }
    }

    private void holdWeapon() {
        holdItem(HunterKit.bestWeapon(inventory));
    }

    /** V ruce drží jen kopii (originál zůstává v inventáři). */
    private void holdItem(ItemStack s) {
        if (s.isEmpty()) {
            if (!getMainHandStack().isEmpty()) equipStack(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            return;
        }
        if (getMainHandStack().getItem() != s.getItem()) {
            ItemStack c = s.copy();
            c.setCount(1);
            equipStack(EquipmentSlot.MAINHAND, c);
        }
    }

    // ================================================================== sbírání věcí

    private void pickUpItems() {
        Box box = this.getBoundingBox().expand(1.2, 0.6, 1.2);
        for (ItemEntity item : this.world.getEntitiesByClass(ItemEntity.class, box,
                e -> e.isAlive() && !e.cannotPickup() && !this.getUuid().equals(e.getThrower()))) {
            ItemStack stack = HunterKit.smelt(item.getStack().copy());
            int before = stack.getCount();
            ItemStack rest = inventory.addStack(stack);
            if (rest.isEmpty()) {
                this.sendPickup(item, before);
                item.discard();
            } else if (rest.getCount() < before) {
                item.setStack(rest);
            }
        }
    }

    private void addToInventory(ItemStack s) {
        ItemStack rest = inventory.addStack(HunterKit.smelt(s));
        if (!rest.isEmpty()) this.dropStack(rest);
    }

    // ================================================================== smrt, NBT, zvuky

    @Override
    protected void dropInventory() {
        for (int i = 0; i < inventory.size(); i++) {
            ItemStack s = inventory.removeStack(i);
            if (!s.isEmpty()) this.dropStack(s);
        }
    }

    @Override
    public void onDeath(DamageSource source) {
        resetBreaking();
        if (tablePos != null && this.world.getBlockState(tablePos).isOf(Blocks.CRAFTING_TABLE)) {
            this.world.breakBlock(tablePos, false, this);
            inventory.addStack(new ItemStack(Items.CRAFTING_TABLE));
        }
        super.onDeath(source);
        if (this.world instanceof ServerWorld sw) ManhuntGame.onHunterDeath(sw, this, source);
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (circling && source.getAttacker() instanceof net.minecraft.entity.player.PlayerEntity
                && this.world instanceof ServerWorld sw) {
            ManhuntGame.releaseWaiting(sw.getServer());
        }
        return super.damage(source, amount);
    }

    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        return false;
    }

    @Override
    protected boolean isDisallowedInPeaceful() {
        return false;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_PLAYER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_PLAYER_DEATH;
    }

    @Override
    protected SoundEvent getSwimSound() {
        return SoundEvents.ENTITY_PLAYER_SWIM;
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("HunterIndex", hunterIndex);
        nbt.putInt("HunterGen", generation);
        nbt.putInt("HunterDifficulty", difficulty.ordinal());
        nbt.put("HunterInv", inventory.toNbtList());
        nbt.putBoolean("HunterHasBed", hasBed);
        nbt.putBoolean("HunterRush", rush);
        nbt.putBoolean("HunterCircling", circling);
        nbt.putFloat("HunterCircleAngle", circleAngle);
        nbt.putLong("HunterPersonality", personality);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        hunterIndex = nbt.getInt("HunterIndex");
        generation = nbt.getInt("HunterGen");
        difficulty = ManhuntDifficulty.byIndex(nbt.getInt("HunterDifficulty"));
        inventory.readNbtList(nbt.getList("HunterInv", NbtElement.COMPOUND_TYPE));
        hasBed = nbt.getBoolean("HunterHasBed");
        rush = nbt.getBoolean("HunterRush");
        circling = nbt.getBoolean("HunterCircling");
        circleAngle = nbt.getFloat("HunterCircleAngle");
        if (nbt.contains("HunterPersonality")) personality = nbt.getLong("HunterPersonality");
        recipeOrder = null;
        applyDifficultyAttributes();
    }
}
