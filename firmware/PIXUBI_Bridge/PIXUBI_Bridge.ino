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
#include <LittleFS.h>
#include <esp_partition.h>
#include <esp_system.h>

#if PIXUBI_USE_OLED
Adafruit_SSD1306 oled(128,64,&Wire,-1);
#else
constexpr int TFT_SCK=18,TFT_MOSI=23,TFT_RST=17,TFT_DC=16;
#ifndef PIXUBI_TFT_SPI_MODE
#define PIXUBI_TFT_SPI_MODE SPI_MODE3
#endif
Adafruit_ST7789 tft(&SPI,-1,TFT_DC,TFT_RST);
// Fixed 7.2 KB band buffer. No large heap allocation before setup().
class BandCanvas : public Adafruit_GFX {
public:
  static constexpr int ROWS=30;
  uint8_t pixels[240*ROWS];
  int top=0;
  BandCanvas():Adafruit_GFX(240,240){}
  void beginBand(int y){top=y;memset(pixels,0,sizeof(pixels));}
  void drawPixel(int16_t x,int16_t y,uint16_t c) override {
    if(x>=0&&x<240&&y>=top&&y<top+ROWS)pixels[(y-top)*240+x]=(uint8_t)c;
  }
  void writeFillRect(int16_t x,int16_t y,int16_t w,int16_t h,uint16_t c) override {
    int l=max(0,(int)x),r=min(240,(int)x+w),a=max(top,(int)y),b=min(top+ROWS,(int)y+h);
    if(l>=r||a>=b)return;
    for(int j=a;j<b;j++)memset(pixels+(j-top)*240+l,(uint8_t)c,r-l);
  }
  void fillRect(int16_t x,int16_t y,int16_t w,int16_t h,uint16_t c) override {writeFillRect(x,y,w,h,c);}
  void fillScreen(uint16_t c) override {memset(pixels,(uint8_t)c,sizeof(pixels));}
  void writeFastHLine(int16_t x,int16_t y,int16_t w,uint16_t c) override {writeFillRect(x,y,w,1,c);}
  void writeFastVLine(int16_t x,int16_t y,int16_t h,uint16_t c) override {writeFillRect(x,y,1,h,c);}
  void drawFastHLine(int16_t x,int16_t y,int16_t w,uint16_t c) override {writeFastHLine(x,y,w,c);}
  void drawFastVLine(int16_t x,int16_t y,int16_t h,uint16_t c) override {writeFastVLine(x,y,h,c);}
};
BandCanvas screen;
unsigned long drawAt=0;
int drawVibration=0;
bool drawOnline=false;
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
bool isOnline(){return synced&&millis()-lastSync<6000&&(linkType!="BT"||(btAuthenticated&&static_cast<bool>(bt.hasClient())));}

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
constexpr int PACK_COUNT=8,PACK_BYTES=COLOR_SIZE*PACK_COUNT;
uint8_t cacheFrame[COLOR_SIZE];
uint16_t cacheParts=0;
bool cacheReady=false,fsReady=false,cacheWriting=false;
int cacheNext=0,activeBank=-1;
uint32_t cacheCrc=0xffffffffu,cacheGeneration=0;
String cacheId="",incomingId="";
const char* bankPath(int bank){return bank==0?"/pixubi0.bin":"/pixubi1.bin";}
uint32_t crcUpdate(uint32_t crc,const uint8_t* p,size_t n){
  while(n--){crc^=*p++;for(int i=0;i<8;i++)crc=(crc>>1)^((crc&1)?0xedb88320u:0);}
  return crc;
}
String crcText(uint32_t crc){char buf[9];snprintf(buf,sizeof(buf),"%08lx",(unsigned long)crc);return String(buf);}
bool validId(const String& id){
  if(id.length()!=8)return false;
  for(int i=0;i<8;i++)if(!((id[i]>='0'&&id[i]<='9')||(id[i]>='a'&&id[i]<='f')))return false;
  return true;
}
bool inspectBank(int bank,uint32_t& generation,String& id){
  File f=LittleFS.open(bankPath(bank),"r");
  if(!f||f.size()!=12+PACK_BYTES)return false;
  char name[9]={0};if(f.read((uint8_t*)&generation,4)!=4||f.read((uint8_t*)name,8)!=8)return false;
  id=String(name);if(!validId(id))return false;
  uint32_t crc=0xffffffffu;
  for(int i=0;i<PACK_COUNT;i++){if(f.read(cacheFrame,COLOR_SIZE)!=COLOR_SIZE)return false;crc=crcUpdate(crc,cacheFrame,COLOR_SIZE);}
  return crcText(crc^0xffffffffu)==id;
}
void loadPack(){
  if(PIXUBI_USE_OLED)return;
  fsReady=LittleFS.begin(false); // Never auto-format a user's partition.
  if(!fsReady){
    // Initialize only a demonstrably erased data partition, never existing files.
    const esp_partition_t* part=esp_partition_find_first(ESP_PARTITION_TYPE_DATA,ESP_PARTITION_SUBTYPE_DATA_SPIFFS,nullptr);
    bool erased=part!=nullptr;uint8_t probe[256];
    if(part)for(size_t offset=0;erased&&offset<part->size;offset+=sizeof(probe)){
      size_t n=min(sizeof(probe),(size_t)part->size-offset);
      if(esp_partition_read(part,offset,probe,n)!=ESP_OK){erased=false;break;}
      for(size_t i=0;i<n;i++)if(probe[i]!=0xff){erased=false;break;}
    }
    if(erased)fsReady=LittleFS.begin(true);
    if(!fsReady){Serial.println("[CACHE] LittleFS unavailable; retained existing partition");return;}
  }
  uint32_t gen=0;String id;
  for(int b=0;b<2;b++)if(inspectBank(b,gen,id)&&(!cacheReady||(int32_t)(gen-cacheGeneration)>0)){
    activeBank=b;cacheGeneration=gen;cacheId=id;cacheReady=true;
  }
  Serial.printf("[CACHE] %s\n",cacheReady?cacheId.c_str():"empty");
}
void abortCache(){
  cacheWriting=false;cacheNext=0;cacheParts=0;
  if(fsReady)LittleFS.remove("/pixubi.tmp");
}
bool startCache(const String& id){
  if(!fsReady||!validId(id))return false;
  abortCache();
  File f=LittleFS.open("/pixubi.tmp","w");
  uint32_t gen=cacheGeneration+1;
  if(!f||f.write((uint8_t*)&gen,4)!=4||f.write((const uint8_t*)id.c_str(),8)!=8)return false;
  f.close();incomingId=id;cacheCrc=0xffffffffu;cacheWriting=true;return true;
}
bool appendCache(int slot){
  if(!cacheWriting||slot!=cacheNext||cacheParts!=0xffff)return false;
  File f=LittleFS.open("/pixubi.tmp","a");
  if(!f||f.write(cacheFrame,COLOR_SIZE)!=COLOR_SIZE){abortCache();return false;}
  f.close();cacheCrc=crcUpdate(cacheCrc,cacheFrame,COLOR_SIZE);cacheNext++;cacheParts=0;return true;
}
bool finishCache(){
  if(!cacheWriting||cacheNext!=PACK_COUNT||crcText(cacheCrc^0xffffffffu)!=incomingId){abortCache();return false;}
  int bank=activeBank==0?1:0;
  LittleFS.remove(bankPath(bank)); // only remove inactive bank
  if(!LittleFS.rename("/pixubi.tmp",bankPath(bank))){abortCache();return false;}
  uint32_t gen;String id;
  if(!inspectBank(bank,gen,id)){abortCache();return false;}
  activeBank=bank;cacheGeneration=gen;cacheId=id;cacheReady=true;cacheWriting=false;cacheNext=0;cacheParts=0;
  Serial.printf("[CACHE] appearance saved: %s\n",cacheId.c_str());return true;
}
bool readCacheFrame(int slot,uint8_t* out){
  if(!cacheReady||slot<0||slot>=PACK_COUNT)return false;
  File f=LittleFS.open(bankPath(activeBank),"r");
  return f&&f.seek(12+slot*COLOR_SIZE)&&f.read(out,COLOR_SIZE)==COLOR_SIZE;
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
  if(frame=="GEOMETRY"){bt.println(PIXUBI_USE_OLED?"BAD":"GEOM/1");return;}
  if(frame=="CACHECAP"){bt.println(!PIXUBI_USE_OLED&&fsReady?"CACHE/2":"BAD");return;}
  if(frame=="CACHEID"){bt.println(cacheReady?cacheId:"NONE");return;}
  if(frame.startsWith("CACHEBEGIN2|")){bt.println(startCache(frame.substring(12))?"OK":"BAD");return;}
  if(frame.startsWith("AC|")){
    int end=frame.indexOf('|',3),part=frame.substring(3,end).toInt();
    if(!cacheWriting||end<4||end>5||part<0||part>=16){bt.println("BAD");return;}
    if(part==0)cacheParts=0;
    if(!decodeFrame(frame.substring(end+1),cacheFrame+part*COLOR_PART,COLOR_PART)){cacheParts=0;bt.println("BAD");return;}
    cacheParts|=uint16_t(1u<<part);bt.println("OK");return;
  }
  if(frame.startsWith("CACHEADD2|")){bt.println(appendCache(frame.substring(10).toInt())?"OK":"BAD");return;}
  if(frame=="CACHECOMMIT2"){bt.println(finishCache()?"OK":"BAD");return;}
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
  bool connected=static_cast<bool>(bt.hasClient());
  if(!connected){
    btAuthenticated=false;btFrame="";btDiscard=false;btWasConnected=false;
    if(cacheWriting)abortCache();colorParts=0;frameParts=0;return;
  }
  if(!btWasConnected){btAuthenticated=false;btFrame="";btDiscard=false;btWasConnected=true;colorReady=false;frameReady=false;}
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
    bool online=isOnline();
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
  tft.startWrite();tft.setAddrWindow(0,screen.top,240,BandCanvas::ROWS);
  for(int y=0;y<BandCanvas::ROWS;y++){
    for(int x=0;x<240;x++)scanline[x]=palette[screen.pixels[y*240+x]];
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
  int y=94+(sleeping?0:(drawAt/330)%3);
  int step=walking?((drawAt/140)%2?5:-5):0;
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
  robotFace(x,y,(drawAt%3100)<140||sleeping,false,ink);
}
void fullVib(int phase){
  screen.fillScreen(BG);uint8_t ink=phase==1?YELLOW:CYAN;
  int x=120+(phase==1?((drawAt/80)%2?6:-6):0);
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
void renderBand(){
  if(drawVibration){fullVib(drawVibration);return;}
  if(!synced&&!cacheReady&&drawAt-bootAt<18000){
    screen.fillScreen(BG);ttext(13,13,"PIXUBI",3,CYAN);
    ttext(13,47,"ST7789 240x240",2,MUTED);
    ttext(13,85,"Wi-Fi: PIXUBI-Connect");
    ttext(13,108,btReady?"BT: PIXUBI-BT":"BT: unavailable");
    ttext(13,142,"Password:",2,MUTED);ttext(13,166,password,2,YELLOW);
  }else{
    bool online=drawOnline;
    room();
    static bool wasOnline=false;
    static unsigned long offlineAt=0;
    static int cachedSlot=-1;
    static String drawnId="";
    static uint8_t offlineFrame[COLOR_SIZE];
    if(!online&&wasOnline)offlineAt=drawAt;
    wasOnline=online;
    const uint8_t* picture=nullptr;
    int shift=0;bool localSprite=false;
    if(online&&colorReady)picture=colorFrame;
    else if(cacheReady){
      unsigned long t=(drawAt-offlineAt)%16000;
      int slot=action=="SLEEP"?6:t<4800?4+(t%3100<180?1:0):t<7200?(t/400)%2:t<9600?2+(t/400)%2:t<11200?7:t<13600?6:4;
      if(drawnId!=cacheId||cachedSlot!=slot){
        if(readCacheFrame(slot,offlineFrame)){cachedSlot=slot;drawnId=cacheId;}else cachedSlot=-1;
      }
      if(cachedSlot>=0){
        picture=offlineFrame;localSprite=true;
        if(action!="SLEEP"){
          if(t>=4800&&t<7200)shift=-28+(int)((t-4800)*56/2400);
          else if(t>=7200&&t<9600)shift=28-(int)((t-7200)*56/2400);
          else shift=-28;
        }
      }
    }else if(colorReady)picture=colorFrame;
    if(picture){
      // The live frame is the entire TwinPainter habitat; cached frames are transparent actors.
      screen.fillRect(0,20,240,179,PANEL);
      if(localSprite){
        screen.fillRect(0,159,240,40,BG);
        for(int x=12;x<240;x+=42)screen.drawFastVLine(x,24,135,GRID);
        for(int y=168;y<199;y+=10)screen.drawFastHLine(0,y,240,GRID);
        screen.drawFastHLine(0,159,240,MUTED);
      }
      for(int i=1;i<16;i++)palette[16+i]=(uint16_t(picture[2*i])<<8)|picture[2*i+1];
      // Explicit geometry: a whole scene is 88x66 at uniform 240/88 scale;
      // a separate 80x72 actor must never be stretched into a 240x179 scene.
      int kind=(picture[COLOR_SIZE-4]==0x50&&picture[COLOR_SIZE-3]==0x58&&picture[COLOR_SIZE-2]==0x47)?picture[COLOR_SIZE-1]:0;
      int sw=kind==1?88:COLOR_W,sh=kind==1?66:COLOR_H;
      int dw=kind==2?180:240,dh=kind==2?162:kind==1?180:179;
      int x0=(240-dw)/2+shift,y0=20+(179-dh)/2;
      for(int dy=max(max(0,screen.top-y0),20-y0);dy<min(min(dh,screen.top+BandCanvas::ROWS-y0),199-y0);dy++){
        int sy=dy*sh/dh;
        for(int dx=0;dx<dw;dx++){
          int sx=dx*sw/dw;
          uint8_t b=picture[32+sy*(sw/2)+sx/2];
          uint8_t index=(sx&1)?b&15:b>>4;
          if(index&&dx+x0>=0&&dx+x0<240)screen.drawPixel(dx+x0,y0+dy,16+index);
        }
      }
    }else if(online&&frameReady){
      // Existing 128x48 1-bit phone frames, scaled into the TFT scene.
      // Nearest-neighbor sampling preserves the phone silhouette and animation.
      for(int dy=max(0,screen.top-83);dy<min(67,screen.top+BandCanvas::ROWS-83);dy++){
        int sy=dy*48/67;
        for(int dx=0;dx<179;dx++){
          int sx=dx*128/179;
          if(liveFrame[sy*16+sx/8]&(0x80>>(sx&7)))screen.drawPixel(58+dx,83+dy,seriesInk());
        }
      }
    }else{
      String priorAction=action,priorView=view;int priorX=position;
      if(!online&&action!="SLEEP"){
        unsigned long t=drawAt%12000;
        action=t<4000?"IDLE":t<10000?"WALK":"WAVE";
        view=t<4000||t>=10000?"FRONT":t<7000?"RIGHT":"LEFT";
        position=t<4000?0:t<7000?(t-4000)*100/3000:t<10000?(100-(t-7000)*100/3000):0;
      }
      colorRobot(true);action=priorAction;view=priorView;position=priorX;
    }
    screen.fillRect(0,0,240,20,PANEL);screen.fillRect(0,199,240,41,PANEL);
    ttext(6,6,series+" "+tier,1,seriesInk());ttext(174,6,"L"+String(level));ttext(212,6,online?linkType:"OFF",1,online?GREEN:MUTED);
    String caption=online&&speech.length()?speech:online?action:cacheReady?"LOCAL":"IDLE";
    int start=(drawAt/350)%max(1,(int)caption.length()-37);
    ttext(6,204,caption.substring(start,start+38),1,MUTED);
    int values[3]={hp,energy,mood};const char* labels[3]={"HP","BAT","MOOD"};int inks[3]={GREEN,YELLOW,CYAN};
    for(int i=0;i<3;i++){
      int x=5+80*i;ttext(x,217,labels[i],1,MUTED);ttext(x+40,217,String(values[i])+"%");
      screen.fillRoundRect(x,229,69,6,2,GRID);
      if(values[i]>0)screen.fillRoundRect(x,229,max(2,values[i]*69/100),6,2,inks[i]);
    }
  }
}
// Freeze the animation clock and link state for the entire banded redraw.
void render(){
  if(!displayOK)return;
  drawAt=millis();drawVibration=vibrationPhase();drawOnline=isOnline();
  for(int y=0;y<240;y+=BandCanvas::ROWS){
    screen.beginBand(y);renderBand();flushTft();
  }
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
  displayOK=true; // static band storage, no allocation needed
  Serial.printf("PIXUBI ST7789 band buffer: %u bytes; heap: %u\n",(unsigned)sizeof(screen.pixels),(unsigned)ESP.getFreeHeap());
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
  Serial.printf("PIXUBI Bridge 2.6.4 Geometry Bluetooth: %s\n",btReady?"OK":"FAIL");
  server.on("/api/info",HTTP_GET,[]{server.send(200,"text/plain","PIXUBI/1");});
  server.on("/api/sync",HTTP_POST,syncState);
  server.on("/api/vibration",HTTP_GET,[]{server.send(200,"text/plain",vibrationStatus());});
  server.on("/api/caps",HTTP_GET,[]{server.send(200,"text/plain","FRAMES/1");});
  server.on("/api/frame",HTTP_POST,httpFrame);
  server.on("/api/display",HTTP_GET,[]{server.send(200,"text/plain",displayCaps());});
  server.on("/api/geometry",HTTP_GET,[]{server.send(200,"text/plain",PIXUBI_USE_OLED?"BAD":"GEOM/1");});
  server.on("/api/color",HTTP_POST,httpColor);
  server.on("/",HTTP_GET,[]{server.send(200,"text/plain","PIXUBI Bridge 2. Wi-Fi or Bluetooth.");});
  server.begin();bootAt=millis();render();
}
void loop(){pollVibration();server.handleClient();pollBluetooth();pollVibration();if(millis()-lastFrame>=100){lastFrame=millis();render();}delay(2);}
