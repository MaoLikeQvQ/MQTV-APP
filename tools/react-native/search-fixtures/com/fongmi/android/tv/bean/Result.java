package com.fongmi.android.tv.bean;
public class Result {
 private java.util.List<Vod> items;
 public Result(){items=java.util.List.of(new Vod());}
 public Result(Vod... values){items=java.util.List.of(values);}
 public java.util.List<Vod> getList(){return items;}
}
