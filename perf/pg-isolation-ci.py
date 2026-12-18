#!/usr/bin/env python3
"""CI-only direct HTTP test against the real Booking-Payment Spring Boot jar and isolated MySQL.
Only loopback addresses; Toss adapter is patched in runner to loopback before build.
"""
import concurrent.futures as cf
import csv, datetime, glob, json, math, os, pathlib, socket, subprocess, threading, time, urllib.request, urllib.error, uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

OUT=pathlib.Path('perf/results/pg-fault-isolation-ci')
OUT.mkdir(parents=True, exist_ok=True)
BASE='http://127.0.0.1:8083'
TOKEN='test-internal-token-secret-0123456789'
USER=str(uuid.uuid4())
RATE=20
SECONDS=20
N=RATE*SECONDS
# These are controlled configuration comparisons on the same revision, not historical deployment metrics.
CASES=[('healthy-current',20,500,5000,0.5),
       ('slow-old-config-model',5,60000,30000,15),
       ('slow-current',20,500,5000,15)]
JAR=next(p for p in glob.glob('build/libs/*.jar') if not p.endswith('-plain.jar'))
HEADERS={'X-Internal-Token':TOKEN,'X-User-Id':USER,'X-Account-Type':'USER'}
mysql=lambda sql: subprocess.run(['docker','exec','-i','nirvana-pg-ci-mysql','mysql','-uroot','-ptest','-N','-B'],input=sql,text=True,check=True,capture_output=True).stdout
def call(path, body=None, timeout=10, headers=None):
    h=dict(HEADERS); h.update(headers or {})
    data=None
    if body is not None:
        h['Content-Type']='application/json'
        data=json.dumps(body).encode()
    req=urllib.request.Request(BASE+path,data=data,headers=h)
    try:
        with urllib.request.urlopen(req,timeout=timeout) as rsp:
            return rsp.status,json.loads(rsp.read())
    except urllib.error.HTTPError as e:
        return e.code,{}
    except (TimeoutError, socket.timeout):
        return -1,{}
    except (urllib.error.URLError, ConnectionError, OSError, ValueError):
        return -2,{}
class Pg(ThreadingHTTPServer):
    daemon_threads=True
    allow_reuse_address=True
    def __init__(self, delay):
        self.delay=delay; self.calls=0; self.active=0; self.peak=0; self.lock=threading.Lock()
        super().__init__(('127.0.0.1',18090), Handler)
class Handler(BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(self,*args): pass
    def do_POST(self):
        if self.path!='/v1/payments/confirm':
            self.send_error(404); return
        if 'chunked' in self.headers.get('Transfer-Encoding','').lower():
            chunks=[]
            while True:
                size=int(self.rfile.readline().strip().split(b';',1)[0],16)
                if size==0:
                    while self.rfile.readline() not in (b'\r\n',b'\n',b''): pass
                    break
                chunks.append(self.rfile.read(size))
                self.rfile.read(2)
            raw=b''.join(chunks)
        else:
            raw=self.rfile.read(int(self.headers.get('Content-Length','0')))
        req=json.loads(raw)
        with self.server.lock:
            self.server.calls+=1; self.server.active+=1; self.server.peak=max(self.server.peak,self.server.active)
        try:
            time.sleep(self.server.delay)
            body=json.dumps({'paymentKey':req['paymentKey'],'orderId':req['orderId'],'totalAmount':req['amount'],
                'status':'DONE','approvedAt':datetime.datetime.now(datetime.timezone.utc).isoformat(),'cancels':[]}).encode()
            self.send_response(200); self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(body)));self.end_headers();self.wfile.write(body)
        except (BrokenPipeError,ConnectionResetError): pass
        finally:
            with self.server.lock:self.server.active-=1
    def do_GET(self): self.send_error(404)

def boot(case, pool, wait, read):
    log=open(OUT/(case+'.app.log'),'w')
    env=os.environ.copy()
    env.update({'DB_USERNAME':'root','DB_PASSWORD':'test','INTERNAL_TOKEN_SECRET':TOKEN,
                'PAYMENT_DB_ENABLED':'false','PAYMENT_TOSS_APPROVAL_MAX_CONNECTIONS':str(pool),
                'PAYMENT_TOSS_APPROVAL_POOL_TIMEOUT':str(wait)+'ms','PAYMENT_TOSS_APPROVAL_RESPONSE_TIMEOUT':str(read)+'ms',
                'PAYMENT_TOSS_APPROVAL_CONNECT_TIMEOUT':'2s','BOOKING_PAYMENT_EVENTS_ENABLED':'false',
                'OUTBOX_DISPATCH_ENABLED':'false','BOOKING_EXPIRY_ENABLED':'false','BOOKING_AUTO_COMPLETE_ENABLED':'false',
                'PAYMENT_APPROVAL_RECOVERY_ENABLED':'false','PAYMENT_REFUND_WORKER_ENABLED':'false',
                'SEAT_HOLD_REDIS_ENABLED':'false'})
    args=['java','-Xmx768m','-jar',JAR,'--spring.profiles.active=local','--server.address=127.0.0.1',
          '--server.port=8083','--spring.datasource.url=jdbc:mysql://127.0.0.1:13320/nirvana_booking?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true',
          '--spring.jpa.hibernate.ddl-auto=create','--spring.jpa.show-sql=false','--spring.kafka.listener.auto-startup=false',
          '--eureka.client.enabled=false','--management.endpoints.web.exposure.include=health,metrics','--server.tomcat.mbeanregistry.enabled=true',
          '--server.tomcat.threads.max=200','--payment.toss.secret-key=test_sk_fake_local_only',
          '--logging.level.root=WARN']
    p=subprocess.Popen(args,env=env,stdout=log,stderr=subprocess.STDOUT)
    try:
        for _ in range(100):
            if p.poll() is not None:raise RuntimeError('app exited: '+case)
            status,data=call('/actuator/health',timeout=2)
            if status==200 and data.get('status')=='UP':return p,log
            time.sleep(1)
        raise RuntimeError('health timeout: '+case)
    except BaseException:
        p.terminate()
        try:p.wait(5)
        except subprocess.TimeoutExpired:p.kill();p.wait()
        log.close();raise
def fixtures():
    bookings=[str(uuid.uuid4()) for _ in range(N+1)]
    values=','.join(f"('{b}','{USER}',12500,UTC_TIMESTAMP()+INTERVAL 1 HOUR,'CI ONLY','OPEN')" for b in bookings)
    mysql('INSERT INTO nirvana_payment.paymentTargets (bookingUuid,userUuid,amount,expiresAt,orderName,status) VALUES '+values+';')
    def prepare(b):
        status,data=call('/api/v1/bookings/'+b+'/payments',{'method':'CARD'},headers={'Idempotency-Key':str(uuid.uuid4())})
        if status!=201 or not data.get('data',{}).get('paymentUuid'):
            raise RuntimeError(f'fixture prepare failed HTTP {status}; no measurement')
        return data['data']
    with cf.ThreadPoolExecutor(max_workers=8) as ex:return list(ex.map(prepare,bookings))
def measure(case, rows, mock):
    results=[]; sampled=[]; stop=threading.Event()
    def sample():
        while not stop.is_set():
            status,data=call('/actuator/metrics/tomcat.threads.busy',timeout=1)
            if status==200:
                sampled.extend(x['value'] for x in data.get('measurements',[]) if 'value'in x)
            stop.wait(.5)
    sampler=threading.Thread(target=sample,daemon=True);sampler.start()
    def req(kind,path,body,scheduled):
        t=time.monotonic(); status,data=call(path,body,timeout=(10 if kind=='approval' else 3))
        return (case,kind,status,data.get('data',{}).get('status',''),round((time.monotonic()-scheduled)*1000,2),round((t-scheduled)*1000,2))
    with cf.ThreadPoolExecutor(max_workers=400) as ex:
        fs=[];start=time.monotonic()+.1
        for i,p in enumerate(rows[:-1]):
            target=start+i/RATE; time.sleep(max(0,target-time.monotonic()))
            pay=p['paymentUuid']; probe=rows[-1]['paymentUuid']
            body={'paymentKey':'fake_'+pay.replace('-',''),'orderId':p['orderId'],'amount':p['amount']}
            fs.append(ex.submit(req,'approval','/api/v1/payments/'+pay+'/confirm',body,target))
            fs.append(ex.submit(req,'probe','/api/v1/payments/'+probe,None,target))
        for f in fs:results.append(f.result())
    stop.set();sampler.join(2)
    return results, max(sampled,default=None), mock.calls,mock.peak,len(sampled)
def percent(xs,p):
    return sorted(xs)[max(0,math.ceil(len(xs)*p)-1)]
def main():
    allrows=[]; totals=[]
    for case,pool,wait,read,delay in CASES:
        mock=Pg(delay);threading.Thread(target=mock.serve_forever,daemon=True).start()
        p=None;log=None
        try:
            p,log=boot(case,pool,wait,read)
            rows=fixtures()
            status,data=call('/api/v1/payments/'+rows[-1]['paymentUuid'])
            if status!=200 or data.get('data',{}).get('status')!='READY':raise RuntimeError('probe preflight failed')
            results,busy,calls,peak,samples=measure(case,rows,mock)
            allrows.extend(results)
            for kind in ('approval','probe'):
                subset=[r for r in results if r[1]==kind]
                good=sum(r[2]==200 and (kind=='probe' or r[3]=='SUCCEEDED') for r in subset)
                x={'case':case,'kind':kind,'requests':len(subset),'success':good,'p95_ms':percent([r[4] for r in subset],.95),
                   'p99_ms':percent([r[4] for r in subset],.99),'client_timeouts':sum(r[2]==-1 for r in subset),
                   'http_200':sum(r[2]==200 for r in subset),'unknown':sum(r[3]=='UNKNOWN' for r in subset),
                   'max_submit_lag_ms':max(r[5] for r in subset),'observed_tomcat_busy_max':busy,'tomcat_samples':samples,
                   'mock_calls':calls,'mock_peak_inflight':peak}
                totals.append(x); print('PG_ISOLATION_RESULT '+json.dumps(x),flush=True)
            with open(OUT/'summary.json','w') as f:json.dump(totals,f,indent=2)
            with open(OUT/'raw.csv','w',newline='') as f:
                w=csv.writer(f);w.writerow(('case','kind','http_status','payment_state','elapsed_ms','submit_lag_ms'));w.writerows(allrows)
            if case=='healthy-current' and (calls< N*.95 or totals[-2]['success']<N*.95):
                raise RuntimeError('healthy approval fixture failed; reject comparisons')
            if calls==0:raise RuntimeError('no Mock PG calls; invalid test')
        finally:
            if p is not None:
                p.terminate()
                try:p.wait(5)
                except subprocess.TimeoutExpired:p.kill();p.wait()
            if log:log.close()
            mock.shutdown();mock.server_close()
if __name__=='__main__':main()
