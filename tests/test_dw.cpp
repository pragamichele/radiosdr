#include "../app/src/main/cpp/dsp/narrow.h"
#include <cstdio>
#include <random>
using namespace dsp;
int main(){
  const double FS=2400000; NarrowChannel a,b; a.init(FS); b.init(FS);
  ChanCfg ca; ca.enabled=true; ca.offset=300000; ca.sql=3; a.setConfig(ca);
  ChanCfg cb=ca; cb.offset=-200000; b.setConfig(cb);
  ChanCfg cc=ca; cc.offset=-212500; NarrowChannel adj; adj.init(FS); adj.setConfig(cc); // canale adiacente 12,5 kHz
  std::mt19937 r(3); std::normal_distribution<float> nd(0,0.01f);
  std::vector<Cpx> x(32768); std::vector<float> o(32768); double ph=0; long t=0; int oa=0,ob=0,oc=0,tot=0;
  for(int blk=0;blk<200;blk++){
    for(auto&c:x){ double tt=t++/FS; ph+=2*PI*2500*0.6*sin(2*PI*1000*tt)/FS; double p=ph-2*PI*200000*tt; c.r=0.3*cos(p)+nd(r); c.i=0.3*sin(p)+nd(r);}
    a.process(x.data(),x.size(),o.data()); b.process(x.data(),x.size(),o.data()); adj.process(x.data(),x.size(),o.data());
    if(blk>20){ oa+=a.open; ob+=b.open; oc+=adj.open; tot++; }
  }
  printf("segnale forte su B: A aperto %d%%, B aperto %d%%, canale adiacente (-12,5 kHz) aperto %d%%\n",100*oa/tot,100*ob/tot,100*oc/tot);
}
