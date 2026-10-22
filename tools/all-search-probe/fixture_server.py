from http.server import ThreadingHTTPServer,BaseHTTPRequestHandler
from urllib.parse import urlparse,parse_qs
import json,time,threading
base='http://127.0.0.1:18746'
counts={}; lock=threading.Lock()
def site(key,api,searchable=1):return dict(key=key,name=key,type=1,api=base+api,searchable=searchable)
class Handler(BaseHTTPRequestHandler):
 def log_message(self,*args):pass
 def do_GET(self):
  u=urlparse(self.path);q=parse_qs(u.query)
  if u.path=='/home':d={'sites':[site('same','/cms/home')],'flags':['homeflag']}
  elif u.path=='/pool':d={'sites':[site(str(i),'/cms/'+str(i)) for i in range(100)]+[site('duplicate','/cms/0'),site('disabled','/cms/disabled',0)],'flags':['poolflag']}
  elif u.path=='/extra':d={'sites':[site('same','/cms/extra'),site('other','/cms/other')],'flags':['extraflag']}
  elif u.path=='/warehouse':d={'urls':[{'url':base+'/extra','name':'extra'},{'url':base+'/nested','name':'nested'}]}
  elif u.path=='/nested':d={'urls':[{'url':base+'/warehouse','name':'cycle'}]}
  elif u.path=='/stats':d=counts
  elif u.path.startswith('/cms/'):
   if 'wd' in q:
    word=q['wd'][0]
    with lock:counts[(u.path+'|'+word)]=counts.get(u.path+'|'+word,0)+1
    time.sleep(.03)
   else:word='fixture'
   d={'page':1,'pagecount':1,'total':1,'list':[{'vod_id':'hit','vod_name':'fixture '+word,'vod_pic':'','type_name':'电影','vod_play_from':'direct','vod_play_url':'第1集$https://example.org/fixture.mp4'}]}
  else:self.send_error(404);return
  raw=json.dumps(d,ensure_ascii=False).encode();self.send_response(200);self.send_header('Content-Type','application/json');self.send_header('Content-Length',str(len(raw)));self.end_headers();self.wfile.write(raw)
ThreadingHTTPServer(('127.0.0.1',18746),Handler).serve_forever()
