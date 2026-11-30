// Calibrazione squelch AM: rumore puro e portanti a vari SNR
#include "../app/src/main/cpp/dsp/narrow.h"
#include "../app/src/main/cpp/dsp/spectrum.h"
#include <cstdio>
#include <random>
using namespace dsp;
void run(double snrDb, bool carrier, int sql, int bw) {
  const double FS=2400000, OFF=300000; NarrowChannel ch; ch.init(FS);
  ChanCfg c; c.enabled=true; c.offset=OFF; c.bw=bw; c.sql=sql; c.mode=1; ch.setConfig(c);
  Spectrum sp; sp.init(2048, FS, 30, 6); sp.setAveraging(0.5f);
  double sigma=0.01; double bn = bw<9000? 7200: 9400;
  double A = std::sqrt(2*sigma*sigma*bn/FS*std::pow(10,snrDb/10)); // potenza portante = SNR * rumore canale
  std::mt19937 r(5); std::normal_distribution<float> nd(0,(float)sigma);
  std::vector<Cpx> x(32768); std::vector<float> o(32768); long t=0; double ns=0; int cnt=0, op=0; double arms=0; long an=0;
  for(int blk=0;blk<220;blk++){
    for(auto&v:x){ double tt=t++/FS; double m = carrier? A*(1+0.5*sin(2*PI*1000*tt)):0; v.r=m*cos(2*PI*OFF*tt)+nd(r); v.i=m*sin(2*PI*OFF*tt)+nd(r);}
    sp.feed(x.data(),x.size()); ch.setNoiseFloor(sp.floorDb()-sp.binOffsetDb());
    int na=ch.process(x.data(),x.size(),o.data());
    if(blk>60){ ns+= -ch.noiseDb; cnt++; op+=ch.open; for(int k=0;k<na;k++){arms+=o[k]*o[k];an++;} }
  }
  printf("bw %d %s SNR %4.1f: SNR misurato %5.2f dB, sql %d aperto %3d%%, audio rms %.3f\n", bw, carrier?"portante":"rumore  ", snrDb, ns/cnt, sql, 100*op/cnt, sqrt(arms/std::max(an,1L)));
}
int main(){
  run(0,false,0,8333); run(0,false,0,25000);
  for(double s: {6.0,10.0,20.0}) run(s,true,0,8333);
  run(0,false,1,8333); run(5,true,3,8333); run(9,true,3,8333); run(12,true,7,25000); run(20,true,7,25000);
}
