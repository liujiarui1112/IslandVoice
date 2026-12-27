package cn.xianjian.islandvoice;

import java.util.*;
import java.util.function.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import static cn.xianjian.islandvoice.protocol.VoiceWire.*;

/** A native client settings screen, also reachable through /bw voice. */
final class VoiceScreen extends Screen {
    private final IslandVoice voice;
    private final Preferences cfg;
    private final Screen previous;
    private final List<String> inputs,outputs;
    private List<Map.Entry<UUID,String>> people=List.of();
    private int x,y,w,tab,page;
    private static final int HEIGHT=224;
    private static final int WHITE=0xfff3f7fc,LIGHT=0xffbad0e1,ACCENT=0xff78ebc4,WARN=0xffffc985;
    private Button listen,mic,check;
    private boolean showGhost,showChoices;
    private final Button[] modes=new Button[3];
    private static final int GHOST_INK=0xffd7baff;
    private int accent(){return switch(voice.audience){case MATCH_ALL->WARN;case GHOST->GHOST_INK;default->ACCENT;};}
    private String audienceHint(){
        if(!voice.connected)return "未连接语音服务";
        if(voice.scope==OFF)return "正在确认对局，暂时停止收发";
        if(voice.scope==LOBBY)return "当前为公共语音，分队开局后默认队内发言";
        if(!voice.selectable)return "此服务器尚未支持切换频道";
        if(voice.pending())return "正在等待服务器确认";
        return switch(voice.audience){
            case GHOST->"与队友和同局亡灵交流，屏蔽敌方活人";
            case MATCH_ALL->voice.fallen?"同局全体都能听到你，包括亡灵":"同局全体可听，敌方亡灵频道除外";
            default->"只有队友能听到你，你仍能听到全体发言";
        };
    }
    VoiceScreen(IslandVoice v,Screen previous){
        super(Component.literal("云岛语音设置"));
        voice=v;cfg=voice.pref;this.previous=previous;
        inputs=v.engine.devices.choices(true);outputs=v.engine.devices.choices(false);
    }
    private static Component txt(String s){return Component.literal(s);}
    private Button button(int left,int top,int width,String name,Runnable action){
        return addRenderableWidget(Button.builder(txt(name),b->action.run()).bounds(left,top,width,20).build());
    }
    private String shortLabel(String s,int limit){return font.width(s)<=limit?s:font.plainSubstrByWidth(s,limit-12)+"…";}
    private void slider(int xx,int yy,int width,int value,int min,int max,String name,String suffix,IntConsumer setter){
        addRenderableWidget(new AbstractSliderButton(xx,yy,width,20,txt(""),(value-min)/(double)(max-min)){
            {updateMessage();}
            private int now(){return min+(int)Math.round(this.value*(max-min));}
            @Override protected void updateMessage(){setMessage(txt(name+"   "+now()+suffix));}
            @Override protected void applyValue(){setter.accept(now());}
        });
    }
    private void switchTab(int n){
        voice.stopCheck();tab=n;page=0;rebuildWidgets();
    }
    @Override protected void init(){
        w=Math.min(334,width-22);x=(width-w)/2;y=Math.max(1,(height-HEIGHT)/2);
        int left=x+10,wide=w-20;
        int third=(wide-6)/3;
        for(int i=0;i<3;i++){
            int n=i;
            var b=button(left+(third+3)*i,y+28,i==2?wide-2*(third+3):third,
                new String[]{"通话设置","设备与试麦","成员音量"}[i],()->switchTab(n));
            b.active=i!=tab;
        }
        mic=listen=check=null;
        Arrays.fill(modes,null);
        showGhost=voice.fallen;showChoices=voice.selectable;
        int half=(wide-4)/2,second=left+half+4;
        if(tab==0){
            mic=button(left,y+56,half,"",voice::toggleMute);
            listen=button(second,y+56,half,"",()->{cfg.listen=!cfg.listen;voice.saveProfile();voice.hello();});
            if(showChoices){
                int n=showGhost?3:2,gap=n==3?3:4;
                int size=n==3?third:half;
                for(int i=0;i<n;i++){
                    int mode=i,offset=i*(size+gap);
                    modes[i]=button(left+offset,y+80,i==n-1?wide-offset:size,"",()->voice.select(mode));
                }
                slider(left,y+104,half,cfg.volume,0,200,"通话音量","%",value->cfg.volume=value);
                slider(second,y+104,half,cfg.gain,-12,24,"输入增益"," dB",value->cfg.gain=value);
            }else{
                slider(left,y+80,wide,cfg.volume,0,200,"通话音量","%",value->cfg.volume=value);
                slider(left,y+104,wide,cfg.gain,-12,24,"输入增益"," dB",value->cfg.gain=value);
            }
            button(left,y+128,half,cfg.activation?"说话方式   音量触发":"说话方式   按键通话",()->{
                cfg.activation=!cfg.activation;voice.stopCheck();voice.saveProfile();rebuildWidgets();
            });
            button(second,y+128,half,cfg.hud?"屏幕提示   开":"屏幕提示   关",()->{cfg.hud=!cfg.hud;voice.saveProfile();rebuildWidgets();});
            if(cfg.activation)slider(left,y+152,wide,cfg.threshold,-60,-10,"触发阈值"," dB",n->cfg.threshold=n);
        }else if(tab==1){
            device(left,y+68,wide,inputs,cfg.input,true);
            device(left,y+106,wide,outputs,cfg.output,false);
            check=button(left,y+134,wide,"",voice::toggleCheck);
        }else{
            people=voice.users.entrySet().stream().sorted(Map.Entry.comparingByValue()).map(e->Map.entry(e.getKey(),e.getValue())).toList();
            int pages=Math.max(1,(people.size()+3)/4);page=Math.min(page,pages-1);
            for(int i=0;i<4&&page*4+i<people.size();i++){
                var entry=people.get(page*4+i);UUID id=entry.getKey();
                slider(left,y+57+i*24,wide,cfg.individual.getOrDefault(id,100),0,200,
                    shortLabel(entry.getValue(),wide-95),"%",n->cfg.individual.put(id,n));
            }
            button(left,y+156,64,"上一页",()->{page--;rebuildWidgets();}).active=page>0;
            button(left+wide-64,y+156,64,"下一页",()->{page++;rebuildWidgets();}).active=page+1<pages;
        }
        button(left,y+196,half,"恢复本页默认",this::restoreDefaults);
        button(second,y+196,half,"完成",this::onClose);
        updateLabels();
    }
    private void restoreDefaults(){
        voice.stopCheck();
        if(tab==0){
            cfg.activation=false;cfg.listen=true;cfg.hud=true;cfg.volume=85;cfg.threshold=-38;cfg.gain=0;
            voice.setMuted(true);voice.select(TEAM_ONLY);voice.hello();
        }else if(tab==1){cfg.input="";cfg.output="";}
        else for(var person:people)cfg.individual.remove(person.getKey());
        voice.saveProfile();
        rebuildWidgets();
    }
    private void device(int left,int top,int size,List<String> choices,String selected,boolean input){
        String value=selected.isEmpty()?"系统默认":selected.split(" / ",2)[0];
        if(!choices.contains(selected))value="不可用  "+value;
        int current=Math.max(0,choices.indexOf(selected));
        button(left,top,23,"<",()->setDevice(choices.get(Math.floorMod(current-1,choices.size())),input));
        button(left+26,top,size-52,shortLabel(value,size-68),()->setDevice(choices.get((current+1)%choices.size()),input));
        button(left+size-23,top,23,">",()->setDevice(choices.get((current+1)%choices.size()),input));
    }
    private void setDevice(String name,boolean input){
        voice.stopCheck();
        if(input)cfg.input=name;else cfg.output=name;voice.saveProfile();rebuildWidgets();
    }
    private void updateLabels(){
        if(mic!=null){
            mic.active=voice.connected&&voice.scope!=OFF;
            mic.setMessage(txt(voice.muted?"麦克风   已静音":"麦克风   已开启"));
            listen.active=voice.connected;
            for(int i=0;i<modes.length;i++){
                Button b=modes[i];if(b==null)continue;
                boolean selected=voice.audience==i;
                String label=i==TEAM_ONLY?"队内发言":i==MATCH_ALL?"全体发言":"亡灵频道";
                b.setMessage(txt((selected?"●  ":"")+label));
                b.active=voice.scope!=OFF&&!selected&&!voice.pending()&&(voice.fallen||i!=GHOST);
            }
        }
        if(listen!=null)listen.setMessage(txt(cfg.listen?"接收语音   开":"接收语音   关"));
        if(check!=null)check.setMessage(txt(voice.checking()?"停止本地试麦   "+Math.max(1,(voice.checkUntil-System.nanoTime()+999999999L)/1000000000L)+" 秒":"开始本地试麦   10 秒"));
    }
    @Override public void tick(){
        if(tab==0&&(showGhost!=voice.fallen||showChoices!=voice.selectable))rebuildWidgets();
        if(tab==2&&(people.size()!=voice.users.size()||people.stream().anyMatch(e->!e.getValue().equals(voice.users.get(e.getKey())))))rebuildWidgets();
        updateLabels();
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float partial){
        g.fill(0,0,width,height,0x86080e19);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float partial){
        g.fill(x-1,y-1,x+w+1,y+HEIGHT+1,0xdd58768c);g.fill(x,y,x+w,y+HEIGHT,0xf1111c2a);
        g.fill(x,y,x+w,y+23,0xff21374c);
        g.text(font,"语音设置",x+10,y+8,WHITE,true);
        var channel=shortLabel(voice.room,w-120);
        g.text(font,channel,x+w-10-font.width(channel),y+8,voice.scope==TEAM?accent():voice.scope>0?ACCENT:WARN,true);
        int third=(w-26)/3,mid=width/2;
        g.fill(x+11+tab*(third+3),y+49,x+9+tab*(third+3)+third,y+51,ACCENT);
        String hint=null;
        if(tab==0){
            if(!cfg.activation)g.centeredText(font,"按住 "+voice.pushKey()+" 说话     "+voice.muteKey()+" 开关麦克风     "+voice.panelKey()+" 设置",mid,y+158,LIGHT);
            if(showChoices&&voice.scope!=OFF&&modes[voice.audience]!=null){
                var selected=modes[voice.audience];
                g.fill(selected.getX()+1,y+100,selected.getX()+selected.getWidth()-1,y+102,accent());
            }
            hint=audienceHint();
        }else if(tab==1){
            g.text(font,"输入设备",x+11,y+56,LIGHT,true);
            g.text(font,"输出设备",x+11,y+94,LIGHT,true);
            int size=w-22;
            g.fill(x+11,y+163,x+w-11,y+169,0xff3b5268);
            double fraction=Math.clamp((voice.engine.level+60)/60d,0,1);
            int level=(int)Math.round(fraction*size);
            if(level>0)g.fill(x+11,y+163,x+11+level,y+169,fraction>.95?WARN:ACCENT);
            int threshold=x+11+(cfg.threshold+60)*size/60;
            g.fill(threshold,y+161,threshold+1,y+171,WHITE);
            hint=voice.checking()?"仅在本机回放，不发送给其他人":"建议佩戴耳机，白线表示音量触发阈值";
        }else{
            if(people.isEmpty()){
                g.centeredText(font,"当前频道还没有其他语音用户",mid,y+90,WHITE);
                g.centeredText(font,"玩家接入后可在这里单独调节音量",mid,y+107,LIGHT);
            }
            g.centeredText(font,(page+1)+" / "+Math.max(1,(people.size()+3)/4),mid,y+162,LIGHT);
            hint="调到 0% 可单独静音，仅影响你的收听";
        }
        var error=!voice.engine.micError.isEmpty()?voice.engine.micError:
            !voice.engine.speakerError.isEmpty()?voice.engine.speakerError:cfg.saveError;
        g.centeredText(font,shortLabel(error.isEmpty()?hint:error,w-20),mid,y+181,error.isEmpty()?LIGHT:WARN);
        super.extractRenderState(g,mx,my,partial);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){minecraft.gui.setScreen(previous);}
    @Override public void removed(){voice.stopCheck();voice.saveProfile();}
}
