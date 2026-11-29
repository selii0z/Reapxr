package fr.reapxr.nativetest;

import fr.reapxr.games.neoforge.MilitaryEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.io.IOException;

@GameTestHolder("reapxr_native_tests")
@PrefixGameTestTemplate(false)
public final class MilitaryEntityTests {
    @GameTest(template="empty")
    public static void registeredTemporaryAvatar(GameTestHelper helper)throws IOException {
        var bot=MilitaryEntities.create(helper.getLevel());
        helper.assertTrue(bot.getType()==MilitaryEntities.BOT.get(),"Wrong registered avatar");
        helper.assertTrue(!bot.militaryActive()&&bot.getMaxHealth()==20
            &&bot.getAttributeValue(Attributes.MOVEMENT_SPEED)>0,"Missing avatar defaults");
        helper.assertTrue(!bot.getType().canSerialize()&&!bot.getType().canSummon(),"Avatar must be temporary");
        bot.discard();
        helper.succeed();
    }
}
