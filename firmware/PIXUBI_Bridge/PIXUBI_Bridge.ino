#include <WiFi.h>
#include <BluetoothSerial.h>
#include <WebServer.h>
#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>
#include <Preferences.h>
#include <esp_system.h>

Adafruit_SSD1306 oled(128,64,&Wire,-1);
WebServer server(80);
BluetoothSerial bt;
bool btReady=false,btAuthenticated=false,btWasConnected=false,btDiscard=false;
String btFrame="",linkType="WF";
Preferences prefs;
String password, series="CLASSIC",tier="MK1",action="IDLE",face="NEUTRAL",view="FRONT",speech="";
int level=1,energy=100,hp=100,mood=100,position=50;
unsigned long lastSync=0,lastFrame=0,bootAt=0;
bool synced=false,displayOK=false;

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
    btAuthenticated=false;btFrame="";btDiscard=false;btWasConnected=false;return;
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
void render(){
  if(!displayOK)return;
  oled.clearDisplay();oled.setTextSize(1);oled.setTextColor(SSD1306_WHITE);
  if(!synced&&millis()-bootAt<18000){
    textAt(0,0,"PIXUBI BRIDGE 2");textAt(0,12,"WiFi: PIXUBI-Connect");textAt(0,24,btReady?"BT: PIXUBI-BT":"BT: unavailable");textAt(0,36,"Password:");textAt(0,48,password);
  }else{
    bool online=synced&&millis()-lastSync<6000;
    textAt(0,0,series+" "+tier);textAt(108,0,online?linkType:"OFF");
    bar(0,10,'E',energy);bar(44,10,'H',hp);bar(88,10,'M',mood);
    if(!online&&action!="SLEEP")action="IDLE";
    drawRobot(online);
    if(online&&speech.length()){oled.fillRect(0,55,128,9,0);int start=(millis()/350)%max(1,(int)speech.length()-19);textAt(0,56,speech.substring(start,start+21));}
    else textAt(0,56,String("L")+level+" "+action);
  }
  oled.display();
}
void setup(){
  Serial.begin(115200);Wire.begin(21,22);displayOK=oled.begin(SSD1306_SWITCHCAPVCC,0x3C);
  prefs.begin("pixubi-bridge",false);password=prefs.getString("ap_pass","");
  if(password.length()<8){char key[13];snprintf(key,sizeof(key),"%08lx%04lx",(unsigned long)esp_random(),(unsigned long)(esp_random()&0xffff));password=key;prefs.putString("ap_pass",password);}
  prefs.end();
  WiFi.mode(WIFI_AP);delay(100);
  IPAddress ip(192,168,4,1);WiFi.softAPConfig(ip,ip,IPAddress(255,255,255,0));
  bool ok=WiFi.softAP("PIXUBI-Connect",password.c_str(),6,false,2);
  Serial.printf("PIXUBI AP: %s | password: %s | IP: %s\n",ok?"OK":"FAIL",password.c_str(),WiFi.softAPIP().toString().c_str());
  bt.enableSSP(false,false);
  btReady=bt.begin("PIXUBI-BT");
  Serial.printf("PIXUBI Bluetooth: %s\n",btReady?"OK":"FAIL");
  server.on("/api/info",HTTP_GET,[]{server.send(200,"text/plain","PIXUBI/1");});
  server.on("/api/sync",HTTP_POST,syncState);
  server.on("/",HTTP_GET,[]{server.send(200,"text/plain","PIXUBI Bridge 2. Wi-Fi or Bluetooth.");});
  server.begin();bootAt=millis();render();
}
void loop(){server.handleClient();pollBluetooth();if(millis()-lastFrame>=100){lastFrame=millis();render();}delay(2);}
