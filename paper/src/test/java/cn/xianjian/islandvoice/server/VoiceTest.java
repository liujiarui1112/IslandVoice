package cn.xianjian.islandvoice.server;

import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

final class VoiceTest {
    @Test void roomsAreScopedToTheActualMatchWorld(){
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        var one=Room.beds(a+"/G");
        assertEquals(one,Room.beds(a+"/G"));
        assertNotEquals(one,Room.beds(a+"/B"));
        assertNotEquals(one,Room.beds(b+"/G"));
        assertEquals("起床战争 · 绿队",one.title());
        assertNotEquals(one,Room.PUBLIC);
        assertEquals(TEAM,one.scope());
    }
    @Test void fallenVoiceIsSymmetricButNeverTransitive(){
        var game=UUID.randomUUID();
        for(String a:List.of("R","B","G","Y"))for(String b:List.of("R","B","G","Y"))
            for(boolean fa:List.of(false,true))for(boolean fb:List.of(false,true)){
                var left=Room.beds(game+"/"+a+(fa?"/D":""));
                var right=Room.beds(game+"/"+b+(fb?"/D":""));
                assertEquals(a.equals(b)||fa&&fb,left.audible(right));
                assertEquals(left.audible(right),right.audible(left));
                assertFalse(left.audible(Room.beds(UUID.randomUUID()+"/"+a+"/D")));
                assertFalse(left.audible(Room.wool("WOOL",game,"RED")));
                assertFalse(left.audible(Room.PUBLIC));
                assertFalse(left.audible(Room.BLOCKED));
            }
        assertFalse(Room.BLOCKED.audible(Room.BLOCKED));
        assertTrue(Room.PUBLIC.audible(Room.PUBLIC));
        assertTrue(Room.beds(game+"/G/D").title().contains("同局阵亡者"));
        assertNotEquals(Room.beds(game+"/G/D"),Room.beds(game+"/G"));
    }
    @Test void invalidPresenceCannotJoinAnyGroup(){
        var game=UUID.randomUUID();
        for(String suffix:List.of("/Y/d","/X/D","/G/","/GDD","/RD","//D","/R/D/D","/R/A"))
            assertEquals(Room.BLOCKED,Room.beds(game+suffix));
        Object arena=new Object();
        assertTrue(Room.wool("WOOL",arena,"RED").audible(Room.wool("WOOL",arena,"RED")));
        assertFalse(Room.wool("WOOL",arena,"RED").audible(Room.wool("WOOL",arena,"BLUE")));
    }
    @Test void otherGamesAreGlobalAndDoNotTakeOver(){
        assertEquals(Room.PUBLIC,Room.wool("DUEL",new Object(),"RED"));
        assertEquals(Room.PUBLIC,Room.wool("DUEL",null,null));
        assertEquals(Room.PUBLIC,Room.beds(""));
        assertEquals(Room.PUBLIC,Room.combine(Room.PUBLIC,Room.PUBLIC));
        var bed=Room.beds(UUID.randomUUID()+"/Y");
        assertEquals(bed,Room.combine(bed,Room.PUBLIC));
    }
    @Test void sameWoolArenaCoordinatesButNewInstanceMeansNewGame(){
        String first=new String("arena"),second=new String("arena");
        var one=Room.wool("WOOL",first,"BLUE");
        assertEquals(one,Room.wool("WOOL",first,"BLUE"));
        assertNotEquals(one,Room.wool("WOOL",first,"RED"));
        assertNotEquals(one,Room.wool("WOOL",second,"BLUE"));
        assertEquals("羊毛争霸 · 蓝队",one.title());
        assertEquals(one,Room.combine(Room.PUBLIC,one));
        assertNotEquals(one,Room.beds(UUID.randomUUID()+"/B"));
    }
    @Test void conflictingOrMissingOwnershipNeverFallsBackToPublic(){
        var w=Room.wool("WOOL",new Object(),"RED");
        assertEquals(Room.BLOCKED,Room.combine(Room.beds(UUID.randomUUID()+"/R"),w));
        assertEquals(Room.BLOCKED,Room.combine(Room.BLOCKED,Room.PUBLIC));
        assertEquals(Room.BLOCKED,Room.combine(Room.PUBLIC,Room.BLOCKED));
        assertEquals(Room.BLOCKED,Room.beds(null));
        assertEquals(Room.BLOCKED,Room.beds("red"));
        assertEquals(Room.BLOCKED,Room.beds(UUID.randomUUID()+"/X"));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",null,"RED"));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",new Object(),null));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",new Object(),"GREEN"));
    }
    @Test void burstAndSteadyRates(){
        var cap=new VoiceRelay.Limit();
        for(int i=0;i<6;i++)assertTrue(cap.take(0));
        assertFalse(cap.take(0));assertFalse(cap.take(0));
        assertTrue(cap.take(1));assertFalse(cap.take(1));
        for(int tick=10;tick<600;tick++){
            assertTrue(cap.take(tick));if(tick%4==0)assertTrue(cap.take(tick));
        }
    }
    @Test void onlyCompleteAudioFrames(){
        byte[] data=new byte[FRAME];
        assertTrue(valid(data));assertEquals(492,up(123,7,data).length);
        data[2]=89;assertFalse(valid(data));
        assertThrows(IllegalArgumentException.class,()->up(123,7,data));
        assertFalse(valid(new byte[FRAME-1]));
        assertFalse(valid(new byte[FRAME+1]));
    }
}
