package cz.manhunt;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.goal.LongDoorInteractGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.item.DyeableItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * AI hunter. Vypadá jako hráč a chová se podobně:
 * stopuje tě na velkou vzdálenost, sprintuje, dělá kritické skoky,
 * staví mosty přes díry, staví pilíře nahoru, prokopává se zdmi i dolů,
 * otevírá dveře, plave a následuje tě do Netheru i do Endu.
 */
public class HunterEntity extends HostileEntity {
    private int hunterIndex;
    private int generation;
    private ManhuntDifficulty difficulty = ManhuntDifficulty.MEDIUM;

    // pohyb / zaseknutí
    private Vec3d lastPos;
    private int stuckTicks;
    private int buildCooldown;

    // kopání
    private BlockPos breakingPos;
    private float breakProgress;
    private int lastBreakStage = -1;

    // stavění pilíře
    private boolean pillaring;
    private int pillarBaseY;
    private int pillarTimer;

    public HunterEntity(EntityType<? extends HostileEntity> type, World world) {
        super(type, world);
        this.experiencePoints = 10;
        this.setPersistent();
        if (this.getNavigation() instanceof MobNavigation nav) {
            nav.setCanPathThroughDoors(true);
            nav.setCanEnterOpenDoors(true);
            nav.setCanSwim(true);
        }
    }

    public static DefaultAttributeContainer.Builder createHunterAttributes() {
        return HostileEntity.createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 20.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.33)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 1.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 64.0)
                .add(EntityAttributes.GENERIC_ARMOR, 0.0);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(0, new SwimGoal(this));
        this.goalSelector.add(2, new MeleeAttackGoal(this, 1.3, true));
        this.goalSelector.add(3, new LongDoorInteractGoal(this, true));
        this.goalSelector.add(8, new LookAroundGoal(this));
        // cíl (hráče) nastavujeme ručně v mobTick, aby nás našel kdekoliv
    }

    // ------------------------------------------------------------------ setup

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
        if (speed != null) speed.setBaseValue(difficulty.speed);
        EntityAttributeInstance dmg = this.getAttributeInstance(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(difficulty.baseDamage);
    }

    public int getHunterIndex() { return hunterIndex; }
    public int getGeneration() { return generation; }

    public void applyGear(int armorTier, int swordTier) {
        this.equipStack(EquipmentSlot.HEAD, armorPiece(armorTier, EquipmentSlot.HEAD));
        this.equipStack(EquipmentSlot.CHEST, armorPiece(armorTier, EquipmentSlot.CHEST));
        this.equipStack(EquipmentSlot.LEGS, armorPiece(armorTier, EquipmentSlot.LEGS));
        this.equipStack(EquipmentSlot.FEET, armorPiece(armorTier, EquipmentSlot.FEET));
        this.equipStack(EquipmentSlot.MAINHAND, sword(swordTier));
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            this.setEquipmentDropChance(slot, 0.0f); // žádné farmení zadarmo diamantů
        }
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
        if (item instanceof DyeableItem dyeable) dyeable.setColor(stack, 0xA02020); // červená kůže
        return stack;
    }

    private static ItemStack sword(int tier) {
        return switch (tier) {
            case 1 -> new ItemStack(Items.WOODEN_SWORD);
            case 2 -> new ItemStack(Items.STONE_SWORD);
            case 3 -> new ItemStack(Items.IRON_SWORD);
            case 4 -> new ItemStack(Items.DIAMOND_SWORD);
            default -> ItemStack.EMPTY;
        };
    }

    // ------------------------------------------------------------------ AI

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(this.world instanceof ServerWorld serverWorld)) return;
        if (buildCooldown > 0) buildCooldown--;

        // regenerace jako u hráče
        if (difficulty.regenTicks > 0 && this.age % difficulty.regenTicks == 0
                && this.getHealth() < this.getMaxHealth() && this.hurtTime == 0) {
            this.heal(1.0f);
        }

        ServerPlayerEntity target = ManhuntGame.getRunner(serverWorld.getServer());
        if (target == null || target.world != this.world) {
            this.setTarget(null);
            resetBreaking();
            pillaring = false;
            this.setSprinting(false);
            return;
        }
        if (this.getTarget() != target) this.setTarget(target);

        double dx = target.getX() - this.getX();
        double dy = target.getY() - this.getY();
        double dz = target.getZ() - this.getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);

        this.getLookControl().lookAt(target, 30.0f, 30.0f);
        this.setSprinting(horiz > 4 && !this.isTouchingWater());

        // detekce zaseknutí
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

        Path path = this.getNavigation().getCurrentPath();
        boolean noFullPath = path == null || !path.reachesTarget();
        boolean idle = this.getNavigation().isIdle();

        // hráč je nad námi -> stavíme pilíř
        if (difficulty.canBuild && buildCooldown <= 0 && this.isOnGround() && dy > 2.5 && horiz < 2.5
                && isPassable(this.getBlockPos().up(2))) {
            startPillar();
            return;
        }

        if (difficulty.canBreak) tickBreaking(dx, dy, dz, horiz);

        // díra / voda / láva mezi námi -> stavíme most
        if (difficulty.canBuild && buildCooldown <= 0 && breakingPos == null && this.isOnGround()
                && horiz > 1.5 && dy > -3 && noFullPath) {
            tryBridge(dx, dz);
        }

        // když navigace nenašla cestu (moc daleko / nedostupné), jdeme přímo za hráčem
        if (idle && horiz > 1.2 && breakingPos == null) {
            this.getMoveControl().moveTo(target.getX(), target.getY(), target.getZ(), 1.3);
            if (stuckTicks >= 20 && this.isOnGround()) this.getJumpControl().setActive();
        }

        // kritické útoky skokem (Hard / Extreme)
        if (difficulty.ordinal() >= ManhuntDifficulty.HARD.ordinal() && horiz < 2.8 && Math.abs(dy) < 1
                && this.isOnGround() && this.random.nextInt(12) == 0) {
            this.getJumpControl().setActive();
        }
    }

    private Direction facingTo(double dx, double dz) {
        return Direction.getFacing((float) dx, 0.0f, (float) dz);
    }

    // ---- kopání

    private void tickBreaking(double dx, double dy, double dz, double horiz) {
        if (breakingPos != null) {
            BlockState state = this.world.getBlockState(breakingPos);
            if (state.isAir() || !canBreak(state, breakingPos)
                    || Vec3d.ofCenter(breakingPos).squaredDistanceTo(this.getPos()) > 20) {
                resetBreaking();
                return;
            }
            this.getNavigation().stop();
            Vec3d c = Vec3d.ofCenter(breakingPos);
            this.getLookControl().lookAt(c.x, c.y, c.z);
            float hardness = state.getHardness(this.world, breakingPos);
            int total = Math.max(4, (int) Math.ceil(hardness * 30.0 / Math.max(0.1, difficulty.breakSpeed)));
            breakProgress += 1.0f / total;
            if (this.age % 5 == 0) this.swingHand(Hand.MAIN_HAND);
            int stage = Math.min(9, (int) (breakProgress * 10));
            if (stage != lastBreakStage) {
                this.world.setBlockBreakingInfo(this.getId(), breakingPos, stage);
                lastBreakStage = stage;
            }
            if (breakProgress >= 1.0f) {
                this.world.breakBlock(breakingPos, true, this);
                this.world.setBlockBreakingInfo(this.getId(), breakingPos, -1);
                breakingPos = null;
                breakProgress = 0;
                lastBreakStage = -1;
                stuckTicks = 0;
            }
            return;
        }

        BlockPos feet = this.getBlockPos();
        BlockPos candidate = null;
        if (dy > 2.5 && horiz < 2.5) {
            candidate = firstBreakable(feet.up(2));                 // uvolni místo nad hlavou pro pilíř
        } else if (dy < -2.5 && horiz < 1.5) {
            candidate = firstBreakable(feet.down());                 // kopej dolů za hráčem
        } else if (stuckTicks >= 20) {
            Direction dir = facingTo(dx, dz);
            BlockPos front = feet.offset(dir);
            if (dy > 0.8) candidate = firstBreakable(feet.up(2), front.up(2), front.up());      // schody nahoru
            else if (dy < -0.8) candidate = firstBreakable(front.up(), front, front.down());   // schody dolů
            else candidate = firstBreakable(front.up(), front);                                 // tunel rovně
        }
        if (candidate != null) {
            breakingPos = candidate;
            breakProgress = 0;
            lastBreakStage = -1;
        }
    }

    private BlockPos firstBreakable(BlockPos... positions) {
        for (BlockPos p : positions) {
            BlockState s = this.world.getBlockState(p);
            if (s.getCollisionShape(this.world, p).isEmpty()) continue;
            return canBreak(s, p) ? p : null;
        }
        return null;
    }

    private boolean canBreak(BlockState state, BlockPos pos) {
        float h = state.getHardness(this.world, pos);
        return h >= 0 && h <= 5.0f && !state.hasBlockEntity(); // ne bedrock/obsidián, ne truhly
    }

    private void resetBreaking() {
        if (breakingPos != null) this.world.setBlockBreakingInfo(this.getId(), breakingPos, -1);
        breakingPos = null;
        breakProgress = 0;
        lastBreakStage = -1;
    }

    // ---- stavění

    private boolean isPassable(BlockPos p) {
        return this.world.getBlockState(p).getCollisionShape(this.world, p).isEmpty();
    }

    private boolean isGap(BlockPos p) {
        return this.world.getBlockState(p).getMaterial().isReplaceable();
    }

    private void placeBlock(BlockPos p) {
        this.world.setBlockState(p, Blocks.COBBLESTONE.getDefaultState());
        this.world.playSound(null, p, SoundEvents.BLOCK_STONE_PLACE, SoundCategory.BLOCKS, 1.0f, 0.9f);
        this.swingHand(Hand.MAIN_HAND);
    }

    private void tryBridge(double dx, double dz) {
        BlockPos feet = this.getBlockPos();
        BlockPos front = feet.offset(facingTo(dx, dz));
        BlockPos floor = front.down();
        if (isPassable(front) && isPassable(front.up()) && isGap(floor) && isGap(floor.down())) {
            placeBlock(floor);
            buildCooldown = difficulty == ManhuntDifficulty.EXTREME ? 3 : 6;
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
            placeBlock(base);
            pillaring = false;
            buildCooldown = 3;
            return;
        }
        if (pillarTimer > 25) pillaring = false;
    }

    // ------------------------------------------------------------------ smrt, despawn, zvuky, NBT

    @Override
    public void onDeath(DamageSource source) {
        resetBreaking();
        super.onDeath(source);
        if (this.world instanceof ServerWorld sw) ManhuntGame.onHunterDeath(sw, this, source);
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
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        hunterIndex = nbt.getInt("HunterIndex");
        generation = nbt.getInt("HunterGen");
        difficulty = ManhuntDifficulty.byIndex(nbt.getInt("HunterDifficulty"));
        applyDifficultyAttributes();
    }
}
