FROM mcr.microsoft.com/dotnet/sdk:11.0-resolute-aot AS build
WORKDIR /src
ENV DOTNET_ROLL_FORWARD=Major
COPY Core/*.csproj Core/
COPY Web/*.csproj Web/
RUN dotnet restore Web -r linux-x64 -p:PublishAot=true
COPY Core/ Core/
COPY Web/ Web/
RUN dotnet publish Web --no-restore -c Release -r linux-x64 -p:PublishAot=true -o /out \
    && test -s /out/wwwroot/openapi/v1.json \
    && find /out -type f \( -name '*.dbg' -o -name '*.pdb' \) -delete

FROM mcr.microsoft.com/dotnet/runtime-deps:11.0-resolute-chiseled-extra
WORKDIR /app
COPY --from=build /out .
USER $APP_UID
ENV ASPNETCORE_HTTP_PORTS=8080 TMPDIR=/tmp
EXPOSE 8080
ENTRYPOINT ["./LAHistoricalMarkers.Web"]
