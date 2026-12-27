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
    // Five valid roles in order: alive team, alive all, dead team, dead all, ghost.
    @Test void everyDirectedPairForEveryGameAndColor(){
        int[] modes={TEAM_ONLY,MATCH_ALL,TEAM_ONLY,MATCH_ALL,GHOST};
        String[] toEnemy={"00000","11110","00000","11111","00111"};
        UUID game=UUID.randomUUID(),other=UUID.randomUUID();
        for(String mode:List.of("BEDS","WOOL")){
            var colors=mode.equals("BEDS")?List.of("R","B","G","Y"):List.of("RED","BLUE");
            for(String a:colors)for(String b:colors)for(int i=0;i<5;i++)for(int j=0;j<5;j++){
                Room sender=room(mode,game,a,i>=2),listener=room(mode,game,b,j>=2);
                assertEquals(a.equals(b)||toEnemy[i].charAt(j)=='1',sender.reaches(listener,modes[i],modes[j]),
                    mode+" "+a+i+" -> "+b+j);
                assertFalse(sender.reaches(room(mode,other,b,j>=2),modes[i],modes[j]));
                assertFalse(sender.reaches(Room.PUBLIC,modes[i],modes[j]));
                assertFalse(sender.reaches(Room.BLOCKED,modes[i],modes[j]));
                assertFalse(sender.reaches(room(mode.equals("WOOL")?"BEDS":"WOOL",game,mode.equals("WOOL")?"R":"RED",true),modes[i],modes[j]));
                assertFalse(sender.reaches(listener,-1,modes[j]));
                assertFalse(sender.reaches(listener,modes[i],3));
            }
        }
        assertFalse(Room.BLOCKED.reaches(Room.BLOCKED,TEAM_ONLY,TEAM_ONLY));
        assertTrue(Room.PUBLIC.reaches(Room.PUBLIC,TEAM_ONLY,MATCH_ALL));
        assertFalse(Room.PUBLIC.reaches(Room.PUBLIC,GHOST,TEAM_ONLY));
        assertEquals("起床战争 · 绿队 · 亡灵频道",Room.beds(game+"/G/D").title(GHOST));
        assertNotEquals(Room.beds(game+"/G/D"),Room.beds(game+"/G"));
    }
    private static Room room(String mode,UUID game,String color,boolean dead){
        return mode.equals("BEDS")?Room.beds(game+"/"+color+(dead?"/D":"")):Room.wool(mode,game,color,dead);
    }
    @Test void everyGameStartsPrivateEvenAfterAnAllMatch(){
        UUID first=UUID.randomUUID(),second=UUID.randomUUID();
        Room alive=Room.beds(first+"/R"),dead=Room.beds(first+"/R/D"),again=Room.beds(second+"/R");
        var choice=new SpeechChoice();
        for(Room lobby:List.of(Room.PUBLIC,Room.wool("DUEL",first,"RED",false),Room.wool("WOOL",first,"RED",false,"FROZEN",false))){
            choice.enter(lobby);
            for(int i=TEAM_ONLY;i<=GHOST;i++)assertFalse(choice.select(lobby,i));
            choice.enter(alive);assertEquals(TEAM_ONLY,choice.active(alive));
            assertTrue(choice.select(alive,MATCH_ALL));
            choice.enter(alive);assertEquals(MATCH_ALL,choice.active(alive));
            choice.enter(dead);assertTrue(choice.select(dead,GHOST));
            choice.enter(again);assertEquals(TEAM_ONLY,choice.active(again));
            assertFalse(choice.select(dead,GHOST));
            assertTrue(choice.select(again,MATCH_ALL));
        }
        choice.enter(Room.wool("WOOL",second,"RED",false));
        assertEquals(TEAM_ONLY,choice.active(Room.wool("WOOL",second,"RED",false)));
    }
    @Test void revivalRestoresOnlyTheCurrentMatch(){
        var game=UUID.randomUUID();
        for(int mode:List.of(TEAM_ONLY,MATCH_ALL)){
            var choice=new SpeechChoice();
            Room alive=Room.beds(game+"/R"),dead=Room.beds(game+"/R/D");
            choice.enter(alive);
            assertFalse(choice.select(alive,GHOST));assertFalse(choice.select(alive,3));
            assertTrue(choice.select(alive,mode));choice.enter(dead);
            assertEquals(mode,choice.active(dead));assertTrue(choice.select(dead,GHOST));
            choice.enter(Room.BLOCKED);choice.enter(dead);choice.enter(dead);
            assertEquals(GHOST,choice.active(dead));
            choice.enter(alive);assertEquals(mode,choice.active(alive));
            choice.enter(dead);assertEquals(mode,choice.active(dead));
            assertTrue(choice.select(dead,GHOST));assertTrue(choice.select(dead,1-mode));
            assertTrue(choice.select(dead,GHOST));
            choice.enter(alive);assertEquals(1-mode,choice.active(alive));
            choice.enter(Room.PUBLIC);
            assertFalse(choice.select(Room.PUBLIC,MATCH_ALL));
            choice.enter(alive);assertEquals(TEAM_ONLY,choice.active(alive));
        }
    }
    @Test void stateExtensionAndLegacyPrefix()throws Exception{
        for(int mode=0;mode<3;mode++){
            final int choice=mode;
            byte[] state=packet(STATE,o->{o.writeInt(4711);o.writeByte(TEAM);o.writeUTF("红队");
                o.writeByte(SET_AUDIENCE);o.writeByte(choice);o.writeBoolean(true);});
            try(var in=new java.io.DataInputStream(new java.io.ByteArrayInputStream(state))){
                assertEquals(STATE,in.readByte());assertEquals(4711,in.readInt());assertEquals(TEAM,in.readByte());
                assertEquals("红队",in.readUTF());
                assertEquals(new Audience(choice,true,true),readAudience(in,TEAM));
                assertEquals(new Audience(TEAM_ONLY,false,false),readAudience(in,TEAM));
            }
            assertEquals(6,audience(1,choice).length);
        }
        assertThrows(IllegalArgumentException.class,()->audience(0,0));
        assertThrows(IllegalArgumentException.class,()->audience(12,3));
        for(byte[] invalid:List.of(new byte[]{7,2,0},new byte[]{7},new byte[]{7,1,2},new byte[]{7,3,1},new byte[]{1,0,1}))
            assertThrows(java.io.IOException.class,()->readAudience(new java.io.DataInputStream(
                new java.io.ByteArrayInputStream(invalid)),TEAM));
    }
    @Test void onlyTheFirstWoolCountdownIsPublic(){
        Object arena=new Object();
        Room normal=Room.wool("WOOL",arena,"RED",false);
        for(String phase:List.of("WAITING","FROZEN","LIVE","INTERMISSION","VICTORY")){
            for(boolean started:List.of(false,true)){
                boolean lobby=phase.equals("WAITING")||phase.equals("FROZEN")&&!started;
                assertEquals(lobby?Room.PUBLIC:normal,Room.wool("WOOL",arena,"RED",false,phase,started));
                assertEquals(Room.PUBLIC,Room.wool("DUEL",arena,"RED",true,phase,started));
            }
        }
        assertEquals(Room.BLOCKED,Room.wool("WOOL",arena,"RED",false,"UNKNOWN",false));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",arena,"RED",true,null,false));
    }
    @Test void invalidPresenceCannotJoinAnyGroup(){
        var game=UUID.randomUUID();
        for(String suffix:List.of("/Y/d","/X/D","/G/","/GDD","/RD","//D","/R/D/D","/R/A"))
            assertEquals(Room.BLOCKED,Room.beds(game+suffix));
        Object arena=new Object();
        assertTrue(Room.wool("WOOL",arena,"RED",false).reaches(Room.wool("WOOL",arena,"RED",false),TEAM_ONLY,TEAM_ONLY));
        assertFalse(Room.wool("WOOL",arena,"RED",false).reaches(Room.wool("WOOL",arena,"BLUE",false),TEAM_ONLY,TEAM_ONLY));
    }
    @Test void otherGamesAreGlobalAndDoNotTakeOver(){
        assertEquals(Room.PUBLIC,Room.wool("OTHER",new Object(),"RED",false));
        assertEquals(Room.PUBLIC,Room.wool("DUEL",null,null,false));
        assertEquals(Room.PUBLIC,Room.beds(""));
        assertEquals(Room.PUBLIC,Room.combine(Room.PUBLIC,Room.PUBLIC));
        var bed=Room.beds(UUID.randomUUID()+"/Y");
        assertEquals(bed,Room.combine(bed,Room.PUBLIC));
    }
    @Test void sameWoolArenaCoordinatesButNewInstanceMeansNewGame(){
        String first=new String("arena"),second=new String("arena");
        var one=Room.wool("WOOL",first,"BLUE",false);
        assertEquals(one,Room.wool("WOOL",first,"BLUE",false));
        assertNotEquals(one,Room.wool("WOOL",first,"RED",false));
        assertNotEquals(one,Room.wool("WOOL",second,"BLUE",false));
        assertEquals("羊毛争霸 · 蓝队",one.title());
        assertEquals(one,Room.combine(Room.PUBLIC,one));
        assertNotEquals(one,Room.beds(UUID.randomUUID()+"/B"));
    }
    @Test void conflictingOrMissingOwnershipNeverFallsBackToPublic(){
        var w=Room.wool("WOOL",new Object(),"RED",false);
        assertEquals(Room.BLOCKED,Room.combine(Room.beds(UUID.randomUUID()+"/R"),w));
        assertEquals(Room.BLOCKED,Room.combine(Room.BLOCKED,Room.PUBLIC));
        assertEquals(Room.BLOCKED,Room.combine(Room.PUBLIC,Room.BLOCKED));
        assertEquals(Room.BLOCKED,Room.beds(null));
        assertEquals(Room.BLOCKED,Room.beds("red"));
        assertEquals(Room.BLOCKED,Room.beds(UUID.randomUUID()+"/X"));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",null,"RED",false));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",new Object(),null,false));
        assertEquals(Room.BLOCKED,Room.wool("WOOL",new Object(),"GREEN",false));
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
