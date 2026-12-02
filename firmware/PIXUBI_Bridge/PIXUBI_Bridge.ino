#include <WiFi.h>
#include <BluetoothSerial.h>
#include <WebServer.h>
#include <Wire.h>
#include <Adafruit_GFX.h>
// Default: GMT130-V1.0 ST7789. Set PIXUBI_USE_OLED=1 for legacy SSD1306.
#ifndef PIXUBI_USE_OLED
#define PIXUBI_USE_OLED 0
#endif
#if PIXUBI_USE_OLED
#include <Adafruit_SSD1306.h>
#else
#include <SPI.h>
#include <Adafruit_ST7789.h>
#endif
#include <Preferences.h>
#include <esp_system.h>

#if PIXUBI_USE_OLED
Adafruit_SSD1306 oled(128,64,&Wire,-1);
#else
constexpr int TFT_SCK=18,TFT_MOSI=23,TFT_RST=17,TFT_DC=16;
#ifndef PIXUBI_TFT_SPI_MODE
#define PIXUBI_TFT_SPI_MODE SPI_MODE3
#endif
Adafruit_ST7789 tft(&SPI,-1,TFT_DC,TFT_RST);
// 57.6 KB indexed framebuffer, instead of a 115.2 KB RGB565 framebuffer.
GFXcanvas8 screen(240,240);
uint16_t scanline[240];
enum Ink { BG, PANEL, GRID, WHITE, MUTED, CYAN, GREEN, YELLOW, RED, PURPLE, STEEL, DARK };
uint16_t palette[32]={0x0843,0x1128,0x19AB,0xFFFF,0x8D15,0x47FF,0x4F8D,0xFE65,0xFA68,0xAD7F,0x63B0,0x0000};
#endif
WebServer server(80);
BluetoothSerial bt;
bool btReady=false,btAuthenticated=false,btWasConnected=false,btDiscard=false;
String btFrame="",linkType="WF";
Preferences prefs;
String password, series="CLASSIC",tier="MK1",action="IDLE",face="NEUTRAL",view="FRONT",speech="";
int level=1,energy=100,hp=100,mood=100,position=50;
unsigned long lastSync=0,lastFrame=0,bootAt=0;
bool synced=false,displayOK=false;

// SW-18010P digital output; CHANGE works with either comparator polarity.
// ISR catches short pulses even while OLED or Wi-Fi is busy.
constexpr int VIB_PIN=27;
portMUX_TYPE vibMux=portMUX_INITIALIZER_UNLOCKED;
volatile uint32_t vibEdges=0,vibLastUs=0;
uint32_t vibSeen=0,vibLastMs=0,vibEvent=0,vibBoot=0;
bool vibStarted=false;
void IRAM_ATTR onVibration(){
  uint32_t now=micros();
  portENTER_CRITICAL_ISR(&vibMux);
  if(now-vibLastUs>=12000){vibLastUs=now;vibEdges++;}
  portEXIT_CRITICAL_ISR(&vibMux);
}
void pollVibration(){
  portENTER_CRITICAL(&vibMux);
  uint32_t edges=vibEdges;
  portEXIT_CRITICAL(&vibMux);
  if(edges!=vibSeen){
    uint32_t now=millis();
    if(!vibStarted||now-vibLastMs>=2300)vibEvent++;
    vibStarted=true;vibLastMs=now;vibSeen=edges;
  }
}
int vibrationPhase(){
  if(!vibStarted)return 0;
  uint32_t elapsed=millis()-vibLastMs;
  if(elapsed<1600)return 1;
  if(elapsed<2300)return 2;
  vibStarted=false;return 0;
}
String vibrationStatus(){
  return String("VIB/1|")+String(vibBoot)+"|"+String(vibEvent)+"|"+String(vibrationPhase());
}

// Keep the existing phone bitmap protocol available in this firmware.
uint8_t liveFrame[768],pendingFrame[768];
bool frameReady=false;
constexpr int COLOR_W=80,COLOR_H=72,COLOR_SIZE=3072,COLOR_PART=192;
uint8_t colorFrame[COLOR_SIZE],colorPending[COLOR_SIZE];
uint8_t* cachedPack=nullptr;
uint8_t* stagingPack=nullptr;
uint8_t cacheMask=0;
bool cacheReady=false;
void loadPack(){
  if(PIXUBI_USE_OLED)return;
  cachedPack=(uint8_t*)malloc(COLOR_SIZE*4);
  if(!cachedPack)return;
  Preferences p;if(p.begin("pixubi-cache",true)){
    cacheReady=p.getBytesLength("frames")==COLOR_SIZE*4 && p.getBytes("frames",cachedPack,COLOR_SIZE*4)==COLOR_SIZE*4;p.end();
  }
}
uint16_t colorParts=0;
bool colorReady=false;
const char* displayCaps(){return PIXUBI_USE_OLED?"OLED/1":"COLOR/1";}

uint8_t frameParts=0;
int hexDigit(char c){if(c>='0'&&c<='9')return c-'0';if(c>='A'&&c<='F')return c-'A'+10;if(c>='a'&&c<='f')return c-'a'+10;return -1;}
bool decodeFrame(const String& hex,uint8_t* out,size_t n){
  if(hex.length()!=2*n)return false;
  for(size_t i=0;i<n;i++){int a=hexDigit(hex[2*i]),b=hexDigit(hex[2*i+1]);if(a<0||b<0)return false;out[i]=(a<<4)|b;}
  return true;
}
void httpColor(){
  if(PIXUBI_USE_OLED){server.send(400,"text/plain","BAD");return;}
  if(server.hasArg("clear")){colorReady=false;colorParts=0;frameReady=false;server.send(200,"text/plain","OK");return;}
  if(!decodeFrame(server.arg("frame"),colorPending,COLOR_SIZE)){server.send(400,"text/plain","BAD");return;}
  memcpy(colorFrame,colorPending,COLOR_SIZE);colorReady=true;colorParts=0;frameReady=false;server.send(200,"text/plain","OK");
}
void httpFrame(){
  if(server.hasArg("clear")){colorReady=false;colorParts=0;frameReady=false;frameParts=0;server.send(200,"text/plain","OK");return;}
  if(!decodeFrame(server.arg("frame"),pendingFrame,768)){server.send(400,"text/plain","BAD");return;}
  memcpy(liveFrame,pendingFrame,768);colorReady=false;frameReady=true;frameParts=0;server.send(200,"text/plain","OK");
}

String field(const char* key,size_t limit){String s=server.arg(key);return s.substring(0,limit);}
int number(const char* key,int lo,int hi){return constrain(server.arg(key).toInt(),lo,hi);}
void syncState(){
  if(!server.hasArg("series")||!server.hasArg("energy")||!server.hasArg("action")){server.send(400,"text/plain","BAD");return;}
  series=field("series",12);tier=field("tier",8);action=field("action",12);face=field("face",12);view=field("view",8);speech=field("speech",42);
  level=number("level",1,99);energy=number("energy",0,100);hp=number("hp",0,100);mood=number("mood",0,100);position=number("x",0,100);
  lastSync=millis();synced=true;linkType="WF";server.send(200,"text/plain","OK");
}
void handleBtFrame(const String& frame){
  if(frame.startsWith("HELLO|")){
    btAuthenticated=(frame.substring(6)==password);
    bt.println(btAuthenticated?"PIXUBI/2":"DENIED");
    return;
  }
  if(!btAuthenticated){bt.println("DENIED");return;}
  if(frame=="PING"){bt.println("OK");return;}
  if(frame=="CAPS"){bt.println("FRAMES/1");return;}
  if(frame=="DISPLAY"){bt.println(displayCaps());return;}
  if(frame=="CACHECAP"){bt.println(!PIXUBI_USE_OLED&&cachedPack?"CACHE/1":"BAD");return;}
  if(frame=="CACHEBEGIN"){
    if(!cachedPack){bt.println("BAD");return;}
    if(!stagingPack)stagingPack=(uint8_t*)malloc(COLOR_SIZE*4);
    cacheMask=0;bt.println(stagingPack?"OK":"BAD");return;
  }
  if(frame.startsWith("CACHESLOT|")){
    int slot=frame.substring(10).toInt();
    if(!stagingPack||slot<0||slot>3||!colorReady){bt.println("BAD");return;}
    memcpy(stagingPack+slot*COLOR_SIZE,colorFrame,COLOR_SIZE);cacheMask|=1<<slot;bt.println("OK");return;
  }
  if(frame=="CACHECOMMIT"){
    if(!stagingPack||cacheMask!=15){bt.println("BAD");return;}
    bool ok=cacheReady&&memcmp(cachedPack,stagingPack,COLOR_SIZE*4)==0;
    if(!ok){Preferences p;if(p.begin("pixubi-cache",false)){ok=p.putBytes("frames",stagingPack,COLOR_SIZE*4)==COLOR_SIZE*4;p.end();}}
    if(ok){memcpy(cachedPack,stagingPack,COLOR_SIZE*4);cacheReady=true;}
    free(stagingPack);stagingPack=nullptr;cacheMask=0;bt.println(ok?"OK":"BAD");return;
  }
  if(frame=="CLEARCOLOR"){colorReady=false;colorParts=0;frameReady=false;bt.println("OK");return;}
  if(frame.startsWith("CF|")){
    if(PIXUBI_USE_OLED){bt.println("BAD");return;}
    int end=frame.indexOf('|',3);
    if(end<4||end>5){bt.println("BAD");return;}
    for(int i=3;i<end;i++)if(frame[i]<'0'||frame[i]>'9'){bt.println("BAD");return;}
    int part=frame.substring(3,end).toInt();
    if(part<0||part>=16){bt.println("BAD");return;}
    if(part==0)colorParts=0;
    if(!decodeFrame(frame.substring(end+1),colorPending+part*COLOR_PART,COLOR_PART)){colorParts=0;bt.println("BAD");return;}
    colorParts|=uint16_t(1u<<part);
    if(colorParts==0xffff){memcpy(colorFrame,colorPending,COLOR_SIZE);colorReady=true;frameReady=false;colorParts=0;}
    bt.println("OK");return;
  }
  if(frame=="VIBRATION"){bt.println(vibrationStatus());return;}
  if(frame=="CLEARFRAME"){colorReady=false;colorParts=0;frameReady=false;frameParts=0;bt.println("OK");return;}
  if(frame.startsWith("FRAME|")){
    int split=frame.indexOf('|',6);
    if(split!=7||frame[6]<'0'||frame[6]>'3'){bt.println("BAD");return;}
    int part=frame[6]-'0';
    if(part==0)frameParts=0;
    if(!decodeFrame(frame.substring(8),pendingFrame+part*192,192)){frameParts=0;bt.println("BAD");return;}
    frameParts|=1<<part;
    if(frameParts==15){memcpy(liveFrame,pendingFrame,768);colorReady=false;frameReady=true;frameParts=0;}
    bt.println("OK");return;
  }
  if(!frame.startsWith("SYNC|")){bt.println("BAD");return;}
  String v[11];int start=5;
  for(int i=0;i<10;i++){
    int end=frame.indexOf('|',start);
    if(end<0){bt.println("BAD");return;}
    v[i]=frame.substring(start,end);start=end+1;
  }
  v[10]=frame.substring(start);
  series=v[0].substring(0,12);tier=v[1].substring(0,8);
  level=constrain(v[2].toInt(),1,99);energy=constrain(v[3].toInt(),0,100);
  hp=constrain(v[4].toInt(),0,100);mood=constrain(v[5].toInt(),0,100);
  action=v[6].substring(0,12);face=v[7].substring(0,12);view=v[8].substring(0,8);
  position=constrain(v[9].toInt(),0,100);speech=v[10].substring(0,42);
  lastSync=millis();synced=true;linkType="BT";bt.println("OK");
}
void pollBluetooth(){
  if(!btReady)return;
  bool connected=bt.hasClient();
  if(!connected){
    btAuthenticated=false;btFrame="";btDiscard=false;btWasConnected=false;
    if(stagingPack){free(stagingPack);stagingPack=nullptr;cacheMask=0;}return;
  }
  if(!btWasConnected){btAuthenticated=false;btFrame="";btDiscard=false;btWasConnected=true;}
  for(int n=0;n<256&&bt.available();n++){
    char c=(char)bt.read();
    if(c=='\r')continue;
    if(c=='\n'){
      if(!btDiscard)handleBtFrame(btFrame);
      btFrame="";btDiscard=false;
    }else if(!btDiscard){
      if(btFrame.length()<512)btFrame+=c;
      else{btFrame="";btDiscard=true;}
    }
  }
}
#if PIXUBI_USE_OLED
void line(int x,int y,int x2,int y2){oled.drawLine(x,y,x2,y2,SSD1306_WHITE);}
void rect(int x,int y,int w,int h,int r=0){oled.drawRoundRect(x,y,w,h,r,SSD1306_WHITE);}
void textAt(int x,int y,const String& s){oled.setCursor(x,y);oled.print(s);}
void bar(int x,int y,char title,int value){oled.setCursor(x,y);oled.print(title);oled.drawRect(x+8,y,29,7,1);oled.fillRect(x+10,y+2,(value*25)/100,3,1);}
void drawRobot(bool online){
  bool sleeping=action=="SLEEP",walking=online&&(action=="WALK"||action=="RUN");
  bool blink=(millis()%3100)<140||sleeping;
  int t=(millis()/160)%4, bob=sleeping?1:((millis()/400)%2);
  int x=online?map(position,0,100,32,96):64+((millis()/1100)%3-1)*5;
  int y=24+bob,step=walking?((t%2)?3:-3):0;
  bool animal=series=="SYMBIONT"||series=="MYCELIA";
  if(animal){
    rect(x-18,y+2,36,12,5);rect(x-23,y-5,16,14,3);
    for(int i=0;i<4;i++){int a=x-15+i*9;line(a,y+12,a+((i%2)?step:-step),y+21);}
    line(x+17,y+6,x+23,y-2);
    if(series=="MYCELIA"){oled.drawCircle(x+3,y-4,6,1);oled.drawCircle(x+11,y,4,1);}
    if(blink)line(x-20,y,x-14,y);else oled.fillCircle(x-17,y,2,1);
  }else{
    int w=series=="KAGE"?18:24;
    rect(x-w/2,y-8,w,17,series=="NEXUS"?7:3);
    if(blink){line(x-7,y,x-3,y);line(x+3,y,x+7,y);}
    else if(view=="LEFT"||view=="RIGHT"){oled.fillRect(x+(view=="LEFT"?-7:3),y-2,4,5,1);}
    else{oled.fillRect(x-7,y-2,4,5,1);oled.fillRect(x+3,y-2,4,5,1);}
    if(face=="HAPPY")line(x-3,y+5,x+3,y+5);
    rect(x-8,y+10,16,12,2);
    line(x-8,y+12,x-14,y+17+step);line(x+8,y+12,x+14,y+17-step);
    line(x-4,y+22,x-6+step,y+29);line(x+4,y+22,x+6-step,y+29);
    if(series=="KAGE"){line(x+10,y+14,x+23,y-9);line(x+9,y+16,x+13,y+18);}
    if(series=="COMPANION"){line(x-12,y-4,x-15,y+12);line(x+12,y-4,x+15,y+12);}
    if(series=="VALKYRIE"){line(x-11,y-6,x-18,y-12);line(x+11,y-6,x+18,y-12);}
    if(series=="GLITCH"){line(x-13,y-10,x-17,y-10);line(x+13,y+5,x+17,y+5);}
    if(series=="NEXUS"){oled.drawCircle(x,y-12,3,1);oled.drawCircle(x,y+16,3,1);}
    if(tier!="MK1"){rect(x-10,y+9,20,14,3);oled.drawPixel(x,y+15,1);}
    if(tier=="MK4"||tier=="OMEGA"){line(x-9,y+12,x-23,y-5);line(x+9,y+12,x+23,y-5);}
    if(action=="WAVE")line(x+8,y+12,x+16,y-1);
    if(action=="CHARGE"){line(x+19,y+2,x+15,y+9);line(x+15,y+9,x+21,y+9);line(x+21,y+9,x+16,y+16);}
  }
  line(24,54,104,54);
}
void drawVibrationFace(int phase){
  int dx=phase==1?((millis()/80)%2?3:-3):0;
  int x=64+dx;
  rect(x-43,3,86,58,series=="NEXUS"?14:8);
  if(series=="KAGE"){line(x-40,17,x-19,9);line(x+40,17,x+19,9);}
  if(series=="VALKYRIE"||series=="COMPANION"){line(x-42,10,x-53,3);line(x+42,10,x+53,3);}
  if(phase==1){
    for(int e=-1;e<=1;e+=2){
      int ex=x+e*21;
      line(ex-9,19,ex+9,35);line(ex-9,35,ex+9,19);
    }
    oled.drawCircle(x,46,6,1);
    line(3,16,10,11);line(3,33,10,28);line(118,11,125,16);line(118,28,125,33);
  }else{
    line(x-30,26,x-12,26);line(x+12,26,x+30,26);
    oled.drawCircle(x,45,4,1);
  }
}
void render(){
  if(!displayOK)return;
  oled.clearDisplay();oled.setTextSize(1);oled.setTextColor(SSD1306_WHITE);
  int vib=vibrationPhase();
  if(vib!=0){drawVibrationFace(vib);oled.display();return;}
  if(!synced&&millis()-bootAt<18000){
    textAt(0,0,"PIXUBI BRIDGE 2");textAt(0,12,"WiFi: PIXUBI-Connect");textAt(0,24,btReady?"BT: PIXUBI-BT":"BT: unavailable");textAt(0,36,"Password:");textAt(0,48,password);
  }else{
    bool online=synced&&millis()-lastSync<6000;
    textAt(0,0,series+" "+tier);textAt(108,0,online?linkType:"OFF");
    bar(0,10,'E',energy);bar(44,10,'H',hp);bar(88,10,'M',mood);
    if(!online&&action!="SLEEP")action="IDLE";
    if(online&&frameReady){oled.drawBitmap(0,16,liveFrame,128,48,1);}
    else drawRobot(online);
    if(!frameReady&&online&&speech.length()){oled.fillRect(0,55,128,9,0);int start=(millis()/350)%max(1,(int)speech.length()-19);textAt(0,56,speech.substring(start,start+21));}
    else if(!online||!frameReady)textAt(0,56,String("L")+level+" "+action);
  }
  oled.display();
}
#else
void flushTft(){
  uint8_t* pixels=screen.getBuffer();
  if(!pixels)return;
  tft.startWrite();tft.setAddrWindow(0,0,240,240);
  for(int y=0;y<240;y++){
    for(int x=0;x<240;x++)scanline[x]=palette[pixels[y*240+x]];
    tft.writePixels(scanline,240,true);
  }
  tft.endWrite();
}
void ttext(int x,int y,const String& s,uint8_t size=1,uint8_t color=WHITE){
  screen.setTextWrap(false);screen.setTextSize(size);screen.setTextColor(color);
  screen.setCursor(x,y);screen.print(s);
}
uint8_t seriesInk(){
  if(series=="KAGE")return PURPLE;
  if(series=="VALKYRIE"||series=="COMPANION")return YELLOW;
  if(series=="SYMBIONT"||series=="MYCELIA")return GREEN;
  if(series=="GLITCH")return RED;
  return CYAN;
}
void drawBar(int y,const char* name,int value,uint8_t ink){
  ttext(8,y,name,1,MUTED);ttext(8,y+11,String(value)+"%",1,WHITE);
  screen.fillRoundRect(8,y+22,40,5,2,GRID);
  if(value>0)screen.fillRoundRect(8,y+22,max(2,value*40/100),5,2,ink);
}
void room(){
  screen.fillScreen(BG);
  screen.fillRoundRect(3,30,50,170,7,PANEL);
  for(int y=42;y<200;y+=20)screen.drawFastHLine(57,y,180,GRID);
  for(int x=60;x<240;x+=20)screen.drawFastVLine(x,34,166,GRID);
  screen.fillRoundRect(56,201,181,35,6,PANEL);
}
void robotFace(int x,int y,bool blink,bool dizzy,uint8_t ink){
  screen.fillRoundRect(x-45,y-30,90,61,15,STEEL);
  screen.drawRoundRect(x-45,y-30,90,61,15,MUTED);
  screen.fillRoundRect(x-39,y-24,78,49,11,DARK);
  if(dizzy){
    for(int e=-1;e<=1;e+=2){int ex=x+e*20;
      for(int i=-1;i<=1;i++){
        screen.drawLine(ex-9,y-11+i,ex+9,y+7+i,ink);
        screen.drawLine(ex+9,y-11+i,ex-9,y+7+i,ink);
      }
    }
    screen.drawCircle(x,y+15,5,ink);
  }else if(blink){
    screen.fillRoundRect(x-29,y-3,18,3,1,ink);screen.fillRoundRect(x+11,y-3,18,3,1,ink);
    screen.drawCircle(x,y+14,3,ink);
  }else{
    int shift=view=="LEFT"?-4:view=="RIGHT"?4:0;
    if(face=="HAPPY"){
      screen.drawCircleHelper(x-20,y+3,10,3,ink);screen.drawCircleHelper(x+20,y+3,10,3,ink);
    }else{
      screen.fillRoundRect(x-28+shift,y-13,16,21,5,ink);
      screen.fillRoundRect(x+12+shift,y-13,16,21,5,ink);
    }
    screen.drawCircleHelper(x,y+8,9,12,ink);
  }
}
void colorRobot(bool online){
  uint8_t ink=seriesInk();
  bool sleeping=action=="SLEEP", walking=online&&(action=="WALK"||action=="RUN");
  int x=online?map(position,0,100,105,187):145;
  int y=94+(sleeping?0:(millis()/330)%3);
  int step=walking?((millis()/140)%2?5:-5):0;
  bool animal=series=="SYMBIONT"||series=="MYCELIA";
  screen.fillRoundRect(x-43,184,86,6,3,GRID);
  if(animal){
    screen.fillRoundRect(x-44,y+20,83,46,14,STEEL);
    for(int i=0;i<4;i++)screen.fillRoundRect(x-39+i*23,y+59+((i%2)?step:-step),13,25,5,STEEL);
  }else{
    screen.fillRoundRect(x-27,y+29,54,40,10,STEEL);
    screen.fillRoundRect(x-13,y+38,26,18,5,DARK);screen.fillCircle(x,y+47,5,ink);
    screen.fillRoundRect(x-39,y+32+step,11,30,5,STEEL);
    screen.fillRoundRect(x+28,y+32-step,11,30,5,STEEL);
    screen.fillRoundRect(x-23,y+64+step,19,23,5,STEEL);
    screen.fillRoundRect(x+4,y+64-step,19,23,5,STEEL);
    if(tier!="MK1")screen.drawRoundRect(x-26,y+30,52,38,9,ink);
    if(tier=="MK4"||tier=="OMEGA"){
      screen.fillTriangle(x-28,y+33,x-46,y+12,x-37,y+57,ink);
      screen.fillTriangle(x+28,y+33,x+46,y+12,x+37,y+57,ink);
    }
    if(series=="KAGE")screen.drawLine(x+34,y+61,x+49,y+9,WHITE);
    if(series=="NEXUS")screen.drawCircle(x,y-38,6,ink);
  }
  robotFace(x,y,(millis()%3100)<140||sleeping,false,ink);
}
void fullVib(int phase){
  screen.fillScreen(BG);uint8_t ink=phase==1?YELLOW:CYAN;
  int x=120+(phase==1?((millis()/80)%2?6:-6):0);
  screen.fillRoundRect(x-99,30,198,180,28,STEEL);
  screen.drawRoundRect(x-99,30,198,180,28,MUTED);
  screen.fillRoundRect(x-88,43,176,154,22,DARK);
  for(int e=-1;e<=1;e+=2){int ex=x+e*43;
    if(phase==1){
      for(int i=-3;i<=3;i++){
        screen.drawLine(ex-23,78+i,ex+23,124+i,ink);
        screen.drawLine(ex+23,78+i,ex-23,124+i,ink);
      }
    }else screen.fillRoundRect(ex-23,99,46,6,3,ink);
  }
  for(int i=0;i<3;i++)screen.drawCircle(x,157,(phase==1?15:8)+i,ink);
}
void render(){
  if(!displayOK)return;
  int vib=vibrationPhase();
  if(vib){fullVib(vib);flushTft();return;}
  if(!synced&&!cacheReady&&millis()-bootAt<18000){
    screen.fillScreen(BG);ttext(13,13,"PIXUBI",3,CYAN);
    ttext(13,47,"ST7789 240x240",2,MUTED);
    ttext(13,85,"Wi-Fi: PIXUBI-Connect");
    ttext(13,108,btReady?"BT: PIXUBI-BT":"BT: unavailable");
    ttext(13,142,"Password:",2,MUTED);ttext(13,166,password,2,YELLOW);
  }else{
    bool online=synced&&millis()-lastSync<6000;
    room();ttext(8,9,series+" "+tier,2,seriesInk());
    ttext(212,13,online?linkType:"OFF",1,online?GREEN:MUTED);
    drawBar(40,"HP",hp,GREEN);drawBar(79,"BAT",energy,YELLOW);drawBar(118,"MOOD",mood,CYAN);
    ttext(8,164,"LV "+String(level),1,WHITE);
    if(!online&&action!="SLEEP")action="IDLE";
    if((!online||!colorReady)&&cacheReady){
      memcpy(colorFrame,cachedPack+((millis()/420)%4)*COLOR_SIZE,COLOR_SIZE);
    }
    if((online&&colorReady)||cacheReady){
      for(int i=1;i<16;i++)palette[16+i]=(uint16_t(colorFrame[2*i])<<8)|colorFrame[2*i+1];
      for(int dy=0;dy<160;dy++){
        int sy=dy*COLOR_H/160;
        for(int dx=0;dx<178;dx++){
          int sx=dx*COLOR_W/178;
          uint8_t b=colorFrame[32+sy*(COLOR_W/2)+sx/2];
          uint8_t index=(sx&1)?b&15:b>>4;
          if(index)screen.drawPixel(58+dx,39+dy,16+index);
        }
      }
    }else if(online&&frameReady){
      // Existing 128x48 1-bit phone frames, scaled into the TFT scene.
      // Nearest-neighbor sampling preserves the phone silhouette and animation.
      for(int dy=0;dy<67;dy++){
        int sy=dy*48/67;
        for(int dx=0;dx<179;dx++){
          int sx=dx*128/179;
          if(liveFrame[sy*16+sx/8]&(0x80>>(sx&7)))screen.drawPixel(58+dx,83+dy,seriesInk());
        }
      }
    }else colorRobot(online);
    ttext(62,207,String("L")+level+" "+action,1,WHITE);
    if(online&&speech.length()){
      int start=(millis()/350)%max(1,(int)speech.length()-27);
      ttext(62,220,speech.substring(start,start+28),1,MUTED);
    }
  }
  flushTft();
}
#endif
void setup(){
  Serial.begin(115200);pinMode(VIB_PIN,INPUT_PULLUP);vibBoot=esp_random();attachInterrupt(digitalPinToInterrupt(VIB_PIN),onVibration,CHANGE);
#if PIXUBI_USE_OLED
  Wire.begin(21,22);displayOK=oled.begin(SSD1306_SWITCHCAPVCC,0x3C);
#else
  SPI.begin(TFT_SCK,-1,TFT_MOSI,-1);
  tft.init(240,240,PIXUBI_TFT_SPI_MODE);
  tft.setSPISpeed(20000000);
  tft.setRotation(0);
  tft.fillScreen(ST77XX_BLACK);
  displayOK=screen.getBuffer()!=nullptr;
  if(!displayOK){tft.setTextColor(ST77XX_RED);tft.setCursor(8,8);tft.print("Framebuffer allocation failed");}
  Serial.printf("PIXUBI ST7789 framebuffer: %s\n",displayOK?"OK":"FAIL");
#endif
  prefs.begin("pixubi-bridge",false);password=prefs.getString("ap_pass","");
  if(password.length()<8){char key[13];snprintf(key,sizeof(key),"%08lx%04lx",(unsigned long)esp_random(),(unsigned long)(esp_random()&0xffff));password=key;prefs.putString("ap_pass",password);}
  prefs.end();
  loadPack();
  WiFi.mode(WIFI_AP);delay(100);
  IPAddress ip(192,168,4,1);WiFi.softAPConfig(ip,ip,IPAddress(255,255,255,0));
  bool ok=WiFi.softAP("PIXUBI-Connect",password.c_str(),6,false,2);
  Serial.printf("PIXUBI AP: %s | password: %s | IP: %s\n",ok?"OK":"FAIL",password.c_str(),WiFi.softAPIP().toString().c_str());
  bt.enableSSP(false,false);
  btReady=static_cast<bool>(bt.begin("PIXUBI-BT")); // Arduino-ESP32 3.x and 4.x
  Serial.printf("PIXUBI Bluetooth: %s\n",btReady?"OK":"FAIL");
  server.on("/api/info",HTTP_GET,[]{server.send(200,"text/plain","PIXUBI/1");});
  server.on("/api/sync",HTTP_POST,syncState);
  server.on("/api/vibration",HTTP_GET,[]{server.send(200,"text/plain",vibrationStatus());});
  server.on("/api/caps",HTTP_GET,[]{server.send(200,"text/plain","FRAMES/1");});
  server.on("/api/frame",HTTP_POST,httpFrame);
  server.on("/api/display",HTTP_GET,[]{server.send(200,"text/plain",displayCaps());});
  server.on("/api/color",HTTP_POST,httpColor);
  server.on("/",HTTP_GET,[]{server.send(200,"text/plain","PIXUBI Bridge 2. Wi-Fi or Bluetooth.");});
  server.begin();bootAt=millis();render();
}
void loop(){pollVibration();server.handleClient();pollBluetooth();pollVibration();if(millis()-lastFrame>=100){lastFrame=millis();render();}delay(2);}
